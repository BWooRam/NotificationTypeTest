#!/usr/bin/env node
/**
 * FCM AndroidConfigV2 테스트 러너
 *
 * Postman 클라우드에서 컬렉션을 fetch하여 Newman으로 실행하고,
 * 실행 전후의 logcat을 수집/분석해서 케이스별 PASS/FAIL 리포트를 생성한다.
 *
 * 사용: node runner.js [--serial R3CW70WL5GL] [--skip-fetch]
 * 필요: fcm-test/.apikey (Postman API Key), 기기 adb 연결, 앱 설치 상태
 */
const fs = require("fs");
const path = require("path");
const { execSync, spawn } = require("child_process");
const crypto = require("crypto");
const newman = require("newman");

// ── 설정 ─────────────────────────────────────────────────────────────────────
const API_KEY_FILE = path.join(__dirname, ".apikey");
const COLLECTION_UID = "1925774-9e191737-0564-4f26-887a-2d4c50025a66"; // Common Test Case
const CACHE_FILE = path.join(__dirname, ".collection-cache.json");
const REPORT = path.join(__dirname, "report.md");
const SETTLE_MS = 45000; // 마지막 전송 후 기기측 이벤트 수집 대기(타임아웃/백업 게시)
const SERIAL = (() => {
  const i = process.argv.indexOf("--serial");
  return i > 0 ? process.argv[i + 1] : "R3CW70WL5GL";
})();

const API_KEY = (() => {
  try { return fs.readFileSync(API_KEY_FILE, "utf8").trim(); }
  catch { return process.env.POSTMAN_API_KEY || ""; }
})();

const adb = (args) => execSync(`adb -s ${SERIAL} ${args}`, { encoding: "utf8" });

// ── Postman fetch ────────────────────────────────────────────────────────────
async function fetchCollection() {
  const res = await fetch(`https://api.getpostman.com/collections/${COLLECTION_UID}`, {
    headers: { "X-Api-Key": API_KEY }
  });
  if (!res.ok) throw new Error(`Postman API ${res.status}: ${await res.text()}`);
  const json = await res.json();
  return json.collection;
}

function collectionHash(obj) {
  return crypto.createHash("sha256").update(JSON.stringify(obj.item)).digest("hex").slice(0, 12);
}

// ── 디바이스에서 FID/토큰 자동 수집 ──────────────────────────────────────────
async function collectDeviceVars() {
  const vars = { device_fid: "", device_token: "" };
  try {
    // 앱 실행 → FID/토큰 로그 유도 (onStart에서 조회)
    // 앱 재실행으로 FID 로그를 확실히 발생시키기 위해 먼저 종료
    try { execSync(`adb -s ${SERIAL} shell am force-stop com.hyundaiht.fcmtest`); } catch {}
    try {
      execSync(`adb -s ${SERIAL} shell monkey -p com.hyundaiht.fcmtest -c android.intent.category.LAUNCHER 1`);
    } catch {}
    await new Promise(r => setTimeout(r, 5000));
    // ENOBUFS 방지: maxBuffer 확대
    // FID 조회는 네트워크 왕복이 필요하므로 폴링 (최대 ~24초)
    for (let attempt = 0; attempt < 6 && !vars.device_fid; attempt++) {
      const dump = execSync(`adb -s ${SERIAL} logcat -d`, { encoding: "utf8", maxBuffer: 200 * 1024 * 1024 });
      const fid = dump.match(/Fetching Firebase Installation ID \(FID\) = ([A-Za-z0-9_:-]+)/);
      if (fid) vars.device_fid = fid[1];
      else await new Promise(r => setTimeout(r, 4000));
    }
    const tok = dump.match(/Fetching FCM registration token = ([A-Za-z0-9_:.:-]+)/);
    if (tok) vars.device_token = tok[1];
  } catch (e) {
    console.warn("logcat 수집 실패:", e.message);
  }
  return vars;
}

// ── logcat 캡처 ──────────────────────────────────────────────────────────────
function startLogcatCapture(outFile) {
  execSync(`adb -s ${SERIAL} logcat -c`);
  const child = spawn("adb", ["-s", SERIAL, "logcat", "-v", "time"], { stdio: ["ignore", "pipe", "ignore"] });
  const stream = fs.createWriteStream(outFile, { flags: "a" });
  child.stdout.pipe(stream);
  return () => { try { child.kill(); } catch {} try { stream.end(); } catch {} };
}

// ── logcat 분석 ──────────────────────────────────────────────────────────────
// 각 uid별 이벤트: 콜백 진입, postNow 성공/거부, 앱렌더 게시, GMS 백업 게시
function parseEvents(logFile) {
  const lines = fs.readFileSync(logFile, "utf8").split(/\r?\n/);
  const events = [];
  const reCallback = /MyFirebaseMessagingService.*onNotificationReceivedV2 \[PID (\d+)\] uid=(\S+) msgId=(\S+) testCase=(\S+)/;
  const rePostNowOK = /MyFirebaseMessagingService.*\[PID (\d+)\] uid=(\S+) manager\.postNow 성공/;
  const rePostNowReject = /MyFirebaseMessagingService.*\[PID (\d+)\] uid=(\S+) manager\.postNow 거부/;
  const reFallback = /NotificationManager\( ?(\d+)\): com\.google\.android\.gms: notify\(0, (FCM-Notification:\d+)/;

  for (const line of lines) {
    const m1 = line.match(reCallback);
    if (m1) {
      events.push({ type: "callback", time: line.slice(0, 12), pid: m1[1], uid: m1[2], msgId: m1[3], testCase: m1[4] });
      continue;
    }
    const m2 = line.match(rePostNowOK);
    if (m2) { events.push({ type: "postNow_ok", time: line.slice(0, 12), pid: m2[1], uid: m2[2] }); continue; }
    const m3 = line.match(rePostNowReject);
    if (m3) { events.push({ type: "postNow_reject", time: line.slice(0, 12), pid: m3[1], uid: m3[2] }); continue; }
    const m4 = line.match(reFallback);
    if (m4) { events.push({ type: "backup_notify", time: line.slice(0, 12), pid: m4[1], tag: m4[2] }); continue; }
  }
  return events;
}

// 백업 게시 이벤트는 uid가 없으므로, "진행 중(응답 반환 전)인 콜백"에 귀속한다.
// 콜백 시작 → postNow 성공/거부(완료) → 다음 콜백... 순서로 진행된다.
function attributeBackups(events) {
  const pending = []; // 아직 postNow 결과가 나오지 않은 콜백
  for (const ev of events) {
    if (ev.type === "callback") { pending.push(ev); }
    else if (ev.type === "backup_notify") {
      const target = pending[pending.length - 1]; // 가장 최근에 시작된 미완료 콜백
      if (target) ev.uid = target.uid;            // 귀속 (이후 uid 그룹핑에 포함)
      // 귀속 대상이 없으면 미귀속 상태로 남긴다 (판정에 오염되지 않도록)
    } else if (ev.type === "postNow_ok" || ev.type === "postNow_reject") {
      const idx = pending.map(p => p.uid).lastIndexOf(ev.uid);
      if (idx >= 0) pending.splice(idx, 1);
    }
  }
}

// ── 판정 규칙 ────────────────────────────────────────────────────────────────
function verdict(requestName, eventsForUid, delaySeconds, http) {
  const hasBackup = eventsForUid.some(e => e.type === "backup_notify");
  const rejected = eventsForUid.some(e => e.type === "postNow_reject");
  const posted = eventsForUid.some(e => e.type === "postNow_ok");

  // 400이 기대되는 케이스 (상호배타 위반, 패키지 불일치)
  if (/불일치/i.test(requestName) && http === "400") return { pass: true, why: "기대대로 400 거부" };
  if (/불일치/i.test(requestName) && http === "200") return { pass: false, why: "불일치인데 수신됨(200)" };
  if (/동시 전송|both/i.test(requestName) && http === "400") return { pass: true, why: "상호배타 위반 400 거부 확인" };

  if (/타임아웃|timeout/i.test(requestName)) {
    if (delaySeconds != null && delaySeconds <= 20) {
      if (hasBackup) return { pass: false, why: "20초 이내인데 백업 게시됨" };
      if (!posted) return { pass: false, why: "postNow 성공 없음" };
      return { pass: true, why: "정상: 앱렌더만 게시(마감 내 완료)" };
    }
    if (!hasBackup) return { pass: false, why: "백업 알림 게시 없음" };
    if (!rejected) return { pass: false, why: "지각 시 postNow 거부 없음(이중 게시 위험)" };
    return { pass: true, why: "백업 게시 + 지각 감지(postNow 거부) → 단일 알림" };
  }
  if (/크래시|crash/i.test(requestName)) {
    if (!hasBackup) return { pass: false, why: "크래시 후 백업 게시 없음" };
    return { pass: true, why: "크래시 후 백업 게시 확인" };
  }
  if (/억제|suppress/i.test(requestName)) {
    if (hasBackup) return { pass: false, why: "한도 내 억제인데 백업 게시됨" };
    return { pass: true, why: "suppress 성공(알림 없음)" };
  }
  if (/콜백 호출|v1 호환|data 값/i.test(requestName)) {
    if (hasBackup) return { pass: false, why: "정상 반환인데 백업 게시됨" };
    if (!posted && !cb) return { pass: false, why: "콜백/게시 흔적 없음" };
    return { pass: true, why: "앱렌더만 게시" };
  }
  return { pass: null, why: "판정 규칙 없음(증거만 수집)" };
}

// ── 메인 ─────────────────────────────────────────────────────────────────────
(async () => {
  if (!API_KEY) { console.error(".apikey 파일 또는 POSTMAN_API_KEY 필요"); process.exit(1); }

  console.log("[1/5] Postman에서 컬렉션 fetch...");
  const collection = await fetchCollection();
  const hash = collectionHash(collection);
  console.log(`  name=${collection.info.name}, requests 추정 완료, hash=${hash}`);

  console.log("[2/5] 기기에서 device_fid/device_token 수집...");
  const deviceVars = await collectDeviceVars();
  if (!deviceVars.device_fid) console.warn("  ⚠ device_fid 미수집 — {{device_fid}} 치환 실패 가능");
  else console.log(`  device_fid=${deviceVars.device_fid}`);
  if (deviceVars.device_token) console.log(`  device_token=${deviceVars.device_token.slice(0, 12)}...`);

  // 컬렉션 변수 병합 (빈 값만 채움 — Postman에서 관리한 값 유지)
  (collection.variable || []).forEach(v => {
    if (!v.value && deviceVars[v.key]) v.value = deviceVars[v.key];
  });
  if (!collection.variable.some(v => v.key === "device_fid") && deviceVars.device_fid) {
    collection.variable.push({ key: "device_fid", value: deviceVars.device_fid });
  }

  console.log("[3/5] logcat 캡처 시작 + Newman 실행...");
  const logFile = path.join(__dirname, "logcat-capture.log");
  try { fs.unlinkSync(logFile); } catch {}
  execSync(`adb -s ${SERIAL} logcat -c`);
  const stopCapture = startLogcatCapture(logFile);

  const summary = await new Promise((resolve, reject) => {
    newman.run(
      { collection, timeoutRequest: 120000, delayRequest: 500 },
      (err, summary) => (err ? reject(err) : resolve(summary))
    );
  });
  console.log("  Newman 실행 완료. 기기측 이벤트 수집 대기...");
  await new Promise(r => setTimeout(r, SETTLE_MS));
  stopCapture();

  console.log("[4/5] 이벤트 분석...");
  const events = parseEvents(logFile);
  attributeBackups(events);

  // uid별 이벤트 그룹핑
  const byUid = {};
  for (const ev of events.filter(e => e.uid)) (byUid[ev.uid] = byUid[ev.uid] || []).push(ev);

  console.log("[5/5] 리포트 생성...");
  let report = "# FCM AndroidConfigV2 테스트 리포트\n\n";
  report += `- 실행: ${new Date().toLocaleString("ko-KR")}\n- 컬렉션: ${collection.info.name} (hash ${hash})\n- 기기: ${SERIAL}\n\n`;

  report += "## 케이스별 판정\n\n| 요청 | uid | HTTP | 판정 | 비고 |\n|---|---|---|---|---|\n";
  const wrapExecs = summary.run.executions || [];
  for (const ex of wrapExecs) {
    const name = ex.item && ex.item.name;
    if (!name) continue;
    let uid = "";
    let delaySeconds = null;
    try {
      const sentBody = ex.request && ex.request.body && ex.request.body.raw;
      const m = sentBody && sentBody.match(/"uid":\s*"([^"]+)"/);
      if (m) uid = m[1];
      const d = sentBody && sentBody.match(/"delay_seconds":\s*"(\d+)"/);
      if (d) delaySeconds = parseInt(d[1], 10);
    } catch {}
    const http = ex.response ? `${ex.response.code}` : "no-resp";
    // uid 없는 요청은 앱 로그가 "uid=null"로 찍는 버킷과 매칭
    const evs = byUid[uid] || (uid === "" ? (byUid["null"] || []) : []);
    const v = verdict(name, evs, delaySeconds, http);
    const mark = v.pass === true ? "PASS" : v.pass === false ? "FAIL" : "-";
    report += `| ${name} | ${uid || "-"} | ${http} | ${mark} | ${v.why} |\n`;
  }
  fs.writeFileSync(REPORT, report, "utf8");

  console.log("\n== 이벤트 요약 (최근) ==");
  for (const ev of events.slice(-15)) {
    console.log(`${ev.time} ${ev.type}${ev.uid ? " uid=" + ev.uid.slice(0, 8) : ""}${ev.pid ? " pid=" + ev.pid : ""}${ev.tag ? " tag=" + ev.tag : ""}`);
  }
  console.log(`\n리포트: ${REPORT}`);
})().catch(e => { console.error("실패:", e.message); process.exit(1); });
