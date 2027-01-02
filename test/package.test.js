const assert = require("node:assert/strict");
const { spawnSync } = require("node:child_process");
const fs = require("node:fs");
const os = require("node:os");
const path = require("node:path");
const test = require("node:test");

function build(t, manifest) {
  const root = fs.mkdtempSync(path.join(os.tmpdir(), "extension-package-"));
  t.after(() => fs.rmSync(root, { recursive: true, force: true }));
  for (const dir of ["icons", "src", "scripts"]) fs.mkdirSync(path.join(root, dir));
  const script = "scripts/build-extension-zip.js";
  fs.copyFileSync(path.resolve(__dirname, "..", script), path.join(root, script));
  const pkg = { name: "sample", version: "1.0.0", type: "commonjs" };
  fs.writeFileSync(path.join(root, "package.json"), JSON.stringify(pkg));
  fs.writeFileSync(
    path.join(root, "manifest.json"),
    JSON.stringify({ version: "1.0.0", ...manifest })
  );
  const result = spawnSync(process.execPath, [script], { cwd: root, encoding: "utf8" });
  assert.notEqual(result.status, 0);
  assert.equal(fs.existsSync(path.join(root, "dist", "sample-1.0.0.zip")), false);
  return result.stderr;
}

test("does not publish a ZIP named for a different version", (t) => {
  assert.match(build(t, { version: "1.0.1" }), /Version mismatch/);
});

test("does not publish a ZIP with a dangling runtime reference", (t) => {
  const manifest = { content_scripts: [{ js: ["src/missing.js"] }] };
  assert.match(build(t, manifest), /src\/missing/);
});
