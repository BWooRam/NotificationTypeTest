// Merge folder JSON fragments into one importable Postman collection.
// Usage: node build-collection.js
const fs = require("fs");
const path = require("path");

const dir = path.join(__dirname);

function readItems(name) {
  const raw = fs.readFileSync(path.join(dir, name), "utf8");
  const obj = JSON.parse(raw);
  const items = Array.isArray(obj.item) ? obj.item : [obj.item];
  // Folder fragment files may wrap a single folder object with its own item array
  if (items.length === 1 && items[0] && Array.isArray(items[0].item)) {
    return items[0].item;
  }
  return items;
}

const bItems = readItems("fcm-v2-B-mutable.json");
const cItems = readItems("fcm-v2-C-notification-fields.json");
const dItems = readItems("fcm-v2-D-common.json");
const efItems = readItems("fcm-v2-EF-environment.json");

const prereqExec = [
  "// Check token expiry: reuse cached access_token if token_expires_at(ms) is in the future",
  "const exp = Number(pm.variables.get('token_expires_at') || 0);",
  "if (Date.now() < exp - 60000) {",
  "  // cached access_token is still valid, reuse",
  "} else {",
  "  console.log('access_token refresh needed: run gcloud auth print-access-token and set env vars.');",
  "}"
];

const collection = {
  info: {
    name: "FCM AndroidConfigV2 Test",
    _postman_id: require("crypto").randomUUID(),
    schema: "https://schema.getpostman.com/json/collection/v2.1.0/collection.json"
  },
  auth: {
    type: "bearer",
    bearer: [{ key: "token", value: "{{access_token}}", type: "string" }]
  },
  event: [
    { listen: "prerequest", script: { type: "text/javascript", exec: prereqExec } }
  ],
  variable: [
    { key: "project_id", value: "fcmtest-58cf8" },
    { key: "device_token", value: "" },
    { key: "access_token", value: "", type: "secret" },
    { key: "token_expires_at", value: "" }
  ],
  item: [
    { name: "B. MutableContent", item: bItems },
    { name: "C. Notification Fields", item: cItems },
    { name: "D. Common Params", item: dItems },
    { name: "E. Environment-States", item: efItems }
  ]
};

const out = JSON.stringify(collection, null, 2);
fs.writeFileSync(path.join(dir, "fcm-v2-collection-full.json"), out, "utf8");
console.log("written:", out.length, "bytes");
