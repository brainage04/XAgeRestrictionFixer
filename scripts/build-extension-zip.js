const { execFileSync } = require("child_process");
const fs = require("fs");
const path = require("path");

const root = path.resolve(__dirname, "..");
const packageJson = require(path.join(root, "package.json"));
const manifest = require(path.join(root, "manifest.json"));
const distDir = path.join(root, "dist");
const entries = ["manifest.json", "icons", "src"];

// Chrome only accepts versions of 1 to 4 dot-separated numbers, each at most
// 65535, without leading zeros and not all zero. The ZIP filename comes from package.json while Chrome reads
// manifest.json, so the two versions must also be identical.
function validateVersion() {
  const version = manifest.version;
  const parts = typeof version === "string" ? version.split(".") : [];
  const valid =
    parts.length >= 1 &&
    parts.length <= 4 &&
    parts.every((part) => /^(0|[1-9]\d*)$/.test(part) && Number(part) <= 65535) &&
    parts.some((part) => part !== "0");

  if (!valid) {
    throw new Error(
      `manifest.json version "${version}" is not a valid Chrome extension version. ` +
        "Use 1 to 4 dot-separated numbers between 0 and 65535, such as 1.0.0, " +
        "without leading zeros and not all zero."
    );
  }

  if (manifest.version !== packageJson.version) {
    throw new Error(
      `Version mismatch: package.json is "${packageJson.version}" but manifest.json is "${manifest.version}". ` +
        "The package and manifest versions must be identical."
    );
  }
}

// Scoped package names such as "@scope/my-ext" would otherwise put the output
// ZIP in a nested directory that does not exist.
function packageStem() {
  const name = packageJson.name;
  const stem = typeof name === "string" ? name.split("/").pop() : "";

  if (!stem || stem === "." || stem === "..") {
    throw new Error(`package.json name "${name}" cannot be used in the output filename.`);
  }

  return stem;
}

validateVersion();

for (const entry of entries) {
  const entryPath = path.join(root, entry);

  if (!fs.existsSync(entryPath)) {
    throw new Error(`Cannot build the extension package: ${entry} is missing.`);
  }

  // A file where a directory belongs (or vice versa) would otherwise be
  // zipped as-is, silently producing a package Chrome cannot load.
  const stat = fs.statSync(entryPath);
  const validType = entry === "manifest.json" ? stat.isFile() : stat.isDirectory();

  if (!validType) {
    throw new Error(
      `Cannot build the extension package: ${entry} must be a ${
        entry === "manifest.json" ? "file" : "directory"
      }.`
    );
  }
}

// zip accepts an existing directory even if a declared entry point is missing.
// Check the same relative paths Chrome will resolve in the uploaded archive.
function checkResource(file) {
  const relative = file.replace(/^\//, "");
  const parts = relative.split("/");
  if (
    !["src", "icons"].includes(parts[0]) ||
    parts.includes("..") ||
    !fs.statSync(path.join(root, relative), { throwIfNoEntry: false })?.isFile()
  ) {
    throw new Error(`Manifest resource is missing from the extension package: ${file}`);
  }
}

const action = manifest.action;
const actionIcons = action?.default_icon;
for (const icon of Object.values(manifest.icons ?? {})) checkResource(icon);
if (typeof actionIcons === "string") checkResource(actionIcons);
else for (const icon of Object.values(actionIcons ?? {})) checkResource(icon);
if (action?.default_popup) checkResource(action.default_popup);
if (manifest.background?.service_worker) checkResource(manifest.background.service_worker);
for (const content of manifest.content_scripts ?? []) {
  for (const file of content.js ?? []) checkResource(file);
  for (const file of content.css ?? []) checkResource(file);
}
for (const rules of manifest.declarative_net_request?.rule_resources ?? []) {
  checkResource(rules.path);
}

const output = path.join(distDir, `${packageStem()}-${packageJson.version}.zip`);

function ensureZip() {
  try {
    execFileSync("zip", ["--version"], { stdio: "ignore" });
  } catch {
    throw new Error("The `zip` command is required to build the Chrome Web Store package.");
  }
}

ensureZip();
fs.mkdirSync(distDir, { recursive: true });
fs.rmSync(output, { force: true });

execFileSync("zip", ["-r", "-MM", output, ...entries], {
  cwd: root,
  stdio: "inherit"
});

console.log(`Built ${path.relative(root, output)}`);
