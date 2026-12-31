/** 从项目根目录运行。仅由浏览器加载本地构建和合成数据，不访问真实 API。 */
const { chromium } = require("playwright-core"), fs = require("fs"), path = require("path"), assert = require("node:assert/strict");
const before = Boolean(process.env.BASELINE_DIST);
const dist = process.env.BASELINE_DIST || "frontend/dist";
const out = process.env.SCREENSHOT_DIR || fs.mkdtempSync(path.join(require("os").tmpdir(), "medai-polish-"));
console.log("Screenshots", out);
fs.mkdirSync(out, { recursive: true });
const rawContent = `主诉：反复胸闷伴胸骨后疼痛 3 天，加重 3 小时。
现病史：患者 3 天前步行上坡时出现胸闷、胸骨后压榨样疼痛，伴少量出汗，每次持续约 10 分钟，休息后逐渐缓解。此后快走、提重物时仍有间断发作，未规律记录发作时间及诱因。今日晨起静息状态下再次出现上述症状，疼痛较前明显，向左肩部放射，伴恶心、乏力，休息后未完全缓解，遂来院就诊。发病以来精神一般，进食较少，夜间睡眠欠佳，二便如常，近期体重无明显变化。
既往史：高血压病史 8 年，间断服药，近期未规律监测血压。2 型糖尿病病史 5 年，平时口服降糖药，具体药名与剂量待核实。否认手术及输血史。
过敏史：青霉素过敏，既往用药后出现全身皮疹。
个人史：吸烟 20 年，约 10 支/日，偶饮酒。近期无长途旅行史。
家族史：父亲有冠心病病史，母亲患高血压。
体格检查：体温 36.7 ℃，心率 102 次/分，血压 158/96 mmHg。神志清楚，双肺呼吸音清，心律齐，双下肢无水肿。
辅助检查：心电图示 V1–V4 导联 ST 段抬高，肌钙蛋白 I 0.86 ng/mL。既往心电图资料暂未提供。
初步计划：留观，复查心电图与心肌损伤标志物，拟请心内科会诊。外院用药清单记录有阿莫西林，尚未核实是否服用。`;
const ev = (value) => {
  const s = rawContent.indexOf(value);
  assert.ok(s >= 0);
  return { value, evidenceQuote: value, startOffset: s, endOffset: s + value.length, matchStatus: "EXACT" };
};
const issues = [
  [1, "MEDIUM", "既往用药信息不完整", "既往降糖药名称及剂量待核实。", "具体药名与剂量待核实"],
  [2, "HIGH", "过敏史与外院用药记录可能冲突", "病历记录青霉素过敏，外院用药清单含阿莫西林。请核对实际用药及过敏反应记录。", "青霉素过敏，既往用药后出现全身皮疹"],
  [3, "LOW", "缺少既往心电图对照", "未附既往检查资料，请核实。", "既往心电图资料暂未提供"],
  [4, "HIGH", "缺少危急值处置记录", "请核实是否有危急值通知及处置记录。"],
  [5, "MEDIUM", "血压复测记录待核实", "请核实是否补充了血压复测记录。", "血压 158/96 mmHg"]
].map(([id, severity, title, description, q]) => ({ id, severity, title, description, issueSource: id % 2 ? "AI" : "RULE", handleStatus: "OPEN", ...q ? ev(q) : { startOffset: null, endOffset: null } }));
const reason = "静息时胸痛加重，伴左肩放射痛、出汗及心电图 ST 段抬高，肌钙蛋白升高。";
const report = {
  recordId: 1, reportId: 3, versionId: 2, versionNo: 2, recordNo: "MR202612300012", recordTitle: "反复胸闷伴胸骨后疼痛 3 天", rawContent,
  patient: { name: "王建国", age: 62, gender: "MALE", allergyHistory: "青霉素过敏" },
  source: "MOCK", status: "PENDING_REVIEW", riskLevel: "HIGH", qcSummaryScore: null,
  riskReason: reason + "合并高血压及糖尿病病史，需警惕急性冠脉事件。",
  summary: "男性，62 岁，反复胸闷伴胸骨后疼痛 3 天，加重 3 小时。" + reason + "既往有高血压、2 型糖尿病及吸烟史，近期用药情况不详。既往青霉素过敏，外院用药清单待核实。",
  structured: {
    chiefComplaint: ev("反复胸闷伴胸骨后疼痛 3 天，加重 3 小时"),
    symptoms: ["胸闷", "胸骨后压榨样疼痛", "乏力"].map(ev),
    pastHistory: [ev("高血压病史 8 年"), ev("2 型糖尿病病史 5 年")],
    allergyHistory: ev("青霉素过敏"),
    abnormalIndicators: [["心率", "102 次/分", "心率增快"], ["血压", "158/96 mmHg", "血压偏高"], ["心电图", "V1–V4 导联 ST 段抬高", "前壁导联 ST 段改变"], ["肌钙蛋白 I", "0.86 ng/mL", "提示心肌损伤"]].map(([name, v, interpretation]) => ({ ...ev(v), name, interpretation }))
  },
  diagnoses: [{ ...ev("V1–V4 导联 ST 段抬高"), name: "急性冠脉综合征", confidence: "HIGH", basis: "胸骨后压榨样疼痛伴左肩放射痛，结合心电图改变及肌钙蛋白升高。" }, { ...ev("高血压病史 8 年"), name: "高血压病", confidence: "MEDIUM", basis: "已有高血压病史，本次测量血压偏高。" }],
  suggestions: { medicationNotes: ["青霉素过敏史与外院阿莫西林用药记录存在冲突，请核实。"], furtherExams: ["复查心电图及心肌损伤标志物。"], followUp: ["记录会诊与复查结果。"] }
};
const pause = (ms) => new Promise((r) => setTimeout(r, ms));
async function run(browser, width, height) {
  const page = await browser.newPage({ viewport: { width, height }, deviceScaleFactor: 1, locale: "zh-CN" });
  page.setDefaultTimeout(8000);
  let mode = "", list = structuredClone(issues), calls = [], errors = [], archive = null;
  page.on("pageerror", (e) => {
    console.log(e);
    errors.push(e.message);
  });
  await page.addInitScript(() => {
    localStorage.setItem("token", "fixture");
    localStorage.setItem("userInfo", JSON.stringify({ role: "DOCTOR", realName: "陈医生", department: "心内科" }));
  });
  await page.route("**/*", async (route) => {
    const req = route.request(), url = new URL(req.url()), u = url.pathname;
    if (!u.startsWith("/api/")) return route.fulfill({ path: path.join(dist, u.startsWith("/assets/") ? "assets/" + path.basename(u) : "index.html") });
    let data = null, code = 200;
    const draft = mode === "draft", missing = mode === "missing", fail = mode === "error", empty = mode === "empty";
    if (u === "/api/stats/workbench") data = {
      overview: { draftCount: 0, pendingReviewCount: 1, reviewedCount: 0 },
      todoRecords: [], riskDistribution: ["HIGH", "MEDIUM", "LOW"].map((riskLevel, i) => ({ riskLevel, count: i ? 0 : 1 }))
    };
    else if (u === "/api/records") data = { list: [], total: 0 };
    else if (u === "/api/records/1" && mode === "record-error") code = 500;
    else if (u === "/api/records/1") data = { id: 1, currentVersionId: 2, currentVersionNo: 2, title: report.recordTitle, patient: report.patient, latestReportId: draft ? null : 3, status: draft ? "DRAFT" : report.status };
    else if (u === "/api/records/1/versions") data = [{ versionId: 2, versionNo: 2, rawContent, hasReport: !draft, reportId: draft ? null : 3 }];
    else if (u === "/api/reports") data = { list: draft ? [] : [report] };
    else if (u === "/api/reports/4") data = { ...report, reportId: 4, recordId: 99, recordTitle: "另一份病历" };
    else if (u === "/api/reports/3") {
      if (mode === "report-error") code = 500;
      else data = { ...report, qcIssues: missing ? null : empty ? [] : list, qcSummaryScore: missing || fail ? null : empty ? 100 : mode === "zero" ? 0 : report.qcSummaryScore, ...archive };
    } else if (u === "/api/reports/3/qc-issues") {
      if (fail) code = 500;
      else data = missing ? null : empty ? [] : list;
    } else if (u.startsWith("/api/qc-issues/") && req.method() === "PATCH") {
      if (mode === "archived-elsewhere") {
        archive = { status: "REVIEWED", doctorComment: "其他页面已归档" };
        return route.fulfill({ json: { code: 409, message: "该报告已完成复核归档（只读），不可再处置质控项" } });
      }
      const id = Number(u.split("/").pop()), body = req.postDataJSON();
      calls.push([id, body.handleStatus]);
      data = Object.assign(list.find((i) => i.id === id), body);
    } else if (u === "/api/reports/3/review" && mode === "conflict") {
      code = 409;
      list[1].handleStatus = "OPEN";
    } else if (u === "/api/versions/2/analyses") {
      if (mode === "version-conflict") {
        return route.fulfill({ json: { code: 409, message: "仅支持对病历当前最新版本发起分析，请切换至最新版本" } });
      }
      data = { reportId: 3 };
      mode = "report-error";
      calls.push("trigger");
    } else if (u === "/api/reports/3/review") {
      archive = { ...req.postDataJSON(), status: "REVIEWED" };
      data = archive;
    } else if (u.endsWith("model-input-preview")) {
      if (mode === "preview-error") code = 500;
      else data = { recordId: 1, versionId: 2, versionNo: 2, mockEnabled: true, previewText: "当前版本测试预览" };
    }
    else {
      errors.push(u);
      code = 404;
    }
    await route.fulfill({ json: { code, data, message: code === 409 ? "尚有未处理的严重(HIGH)质控缺陷，请先处置后再归档" : code === 200 ? "操作成功" : "模拟数据加载失败", requestId: "req-fixture" } });
  });
  const q = (s) => page.locator(s), click = (s) => q(s).first().click();
  const go = async (m, review = false) => {
    mode = m;
    await page.goto("http://medai.test/" + (review ? "reports/3/review" : "records/1/analysis"));
    await q(review ? ".review-workspace" : ".analysis-workspace").waitFor();
    await q(".el-loading-mask").first().waitFor({ state: "hidden" });
    await pause(370);
  };
  const shot = async (name) => {
    await page.mouse.move(0, 0);
    await pause(420);
    if (!before) {
      const coloredBorders = await page.evaluate(() => {
        const result = [];
        for (const el of document.querySelectorAll("body *")) {
          if (!el.getClientRects().length) continue;
          const style = getComputedStyle(el);
          for (const side of ["Top", "Right", "Bottom", "Left"]) {
            const prop = "border" + side;
            if (!parseFloat(style[prop + "Width"]) || ["none", "hidden"].includes(style[prop + "Style"])) continue;
            const [r, g, b, alpha] = style[prop + "Color"].match(/[\d.]+/g).map(Number);
            if (alpha !== 0 && (r !== g || g !== b)) result.push([el.className, side, style[prop + "Color"]]);
          }
        }
        return result;
      });
      assert.deepEqual(coloredBorders, [], width + " " + name + " " + JSON.stringify(coloredBorders));
    }
    await page.screenshot({ path: out + "/" + width + "-" + name + ".png" });
  };
  const measure = async (name) => {
    const info = await page.evaluate(() => {
      const get = (s) => document.querySelector(s), b = (s) => get(s)?.clientWidth;
      return {
        reader: b(".reader-scroll"),
        body: b(".clinical-doc"),
        font: getComputedStyle(get(".section-body")).fontSize,
        right: b(".workspace-scroll"),
        pane: b(".tab-pane"),
        table: b(".indicator-table"),
        overflow: [...document.querySelectorAll(".reader-scroll,.workspace-scroll,.review-scroll,body")].some((e) => e.scrollWidth > e.clientWidth + 1),
        outside: document.documentElement.scrollHeight > innerHeight
      };
    });
    console.log(width, name, JSON.stringify(info));
    if (!before) {
      assert(!info.overflow && !info.outside);
      assert(parseFloat(info.font) >= 15 && parseFloat(info.font) <= 16);
      assert(info.body > 513);
      if (info.table) assert.equal(info.table, info.pane);
    }
  };
  await go("normal");
  await q(".overview-metrics").waitFor();
  await measure("analysis");
  await shot("analysis");
  await click(".tab-btn:nth-child(2)");
  await q(".indicator-table").waitFor();
  await q(".workspace-scroll").evaluate((e) => e.scrollTop = e.scrollHeight);
  await measure("indicators");
  await shot("indicators");
  await click(".tab-btn:nth-child(3)");
  await q(".diag-name").first().waitFor();
  await shot("diagnoses");
  if (!before) {
    assert.match(await q(".diag-conf").first().innerText(), /AI 置信度 高/);
    await click(".diag-head-btn");
    await q(".doc-mark.is-active").waitFor();
    await click(".tab-btn:nth-child(4)");
    await q(".clean-list").first().waitFor();
    assert.equal(await q(".doc-mark.is-active").count(), 0);
  }
  await go("draft");
  await shot("draft");
  await go("error", true);
  await page.waitForTimeout(3100);
  await shot("error");
  await go("normal", true);
  await measure("review");
  await shot("review");
  if (!before) await verify({ page, go, shot, q, click, calls, list, mode: (m) => mode = m, archive: () => archive });
  assert.deepEqual(errors, []);
  await page.close();
}

(async () => {
  const browser = await chromium.launch({ executablePath: process.env.CHROMIUM_PATH || chromium.executablePath(), headless: true });
  try {
    await Promise.all([[1366, 768], [1440, 900], [1920, 1080]].map(([w, h]) => run(browser, w, h)));
  } finally {
    await browser.close();
  }
})().catch((e) => {
  console.error(e);
  process.exitCode = 1;
});
/** 核对单项展开、高亮、筛选推进、归档拦截、失败重试、打印内容。 */
async function verify({ page, go, shot, q, click, calls, list, mode, archive }) {
  const width = page.viewportSize().width;
  const active = async (id) => {
    await page.waitForFunction((expected) => {
      const expanded = document.querySelector(".issue-row.is-expanded");
      return expected ? expanded?.dataset.qcId === String(expected) : !expanded;
    }, id);
    await pause(240);
    const ids = await q(".issue-row.is-expanded").evaluateAll((rows) => rows.map((r) => Number(r.dataset.qcId)));
    const highlights = await q(".doc-mark.is-active").evaluateAll((rows) => rows.map((r) => [r.dataset.evidenceId, r.textContent]));
    const issue = list.find((i) => i.id === id);
    assert.deepEqual(ids, id ? [id] : [], width + " expanded " + id + " got " + ids);
    assert.deepEqual(highlights, issue?.evidenceQuote ? [["qc-" + id, issue.evidenceQuote]] : [], width + " marks for " + id + " got " + JSON.stringify(highlights));
  };
  const row = (n) => click('[data-qc-id="' + n + '"] .issue-head');
  const tab = (n) => click(".qc-tab:nth-child(" + n + ")");
  const act = async (selector, id) => {
    await click(".qc-btn-" + selector);
    await active(id);
  };
  await active(2);
  assert.equal(await q(".issue-row").first().getAttribute("data-qc-id"), "2");
  assert(await q(".archive-btn").isDisabled());
  assert((await q(".comment-input textarea").boundingBox()).height >= 34);
  await row(2);
  await active(null);
  await row(1);
  await active(1);
  await row(4);
  await active(4);
  await shot("unlocated");
  await row(2);
  await active(2);
  await click(".tool-toggle");
  await click('[data-evidence-id="qc-5"]');
  await active(5);
  await click(".tool-toggle");
  await tab(2);
  await active(2);
  await tab(1);
  await row(3);
  await active(3);
  await click(".continue-btn");
  await active(2);
  await click(".note-toggle-btn");
  await q(".note-row input").fill("模拟复核备注");
  await act("confirm", 4);
  assert.equal(list[1].handleNote, "模拟复核备注");
  await act("fixed", null);
  assert.equal((await q(".qc-tab.active").innerText()).replace(/\s+/g, " "), "严重 0");
  assert.equal(await q(".issue-row").count(), 0);
  assert(await q(".archive-btn").isEnabled());
  await pause(1500);
  await shot("high-cleared");
  await tab(3);
  await active(1);
  await row(2);
  await active(2);
  await click(".handled-toggle");
  await active(null);
  await tab(1);
  await active(1);
  await act("ignore", 3);
  await act("confirm", 5);
  await act("confirm", null);
  assert.match(await q(".qc-done-state").innerText(), /全部质控项已处理/);
  assert.deepEqual(calls, [[2, "CONFIRMED"], [4, "FIXED"], [1, "IGNORED"], [3, "CONFIRMED"], [5, "CONFIRMED"]]);
  await q(".comment-input textarea").fill("已核对质控记录（演示）。");
  await pause(1550);
  await shot("done");
  await click(".archive-btn");
  await q(".el-message-box").waitFor();
  assert.equal(archive().doctorComment, "已核对质控记录（演示）。");
  await click(".el-message-box .el-button:not(.el-button--primary)");
  assert(await q(".archive-btn").isDisabled());
  archive().status = "PENDING_REVIEW";
  await go("missing", true);
  assert.match(await q(".qc-status").innerText(), /暂无质控数据/);
  assert(await q(".archive-btn").isDisabled());
  await shot("missing");
  await q(".comment-input textarea").fill("应保留这段意见");
  mode("empty");
  await click(".qc-status button");
  assert.match(await q(".qc-empty").innerText(), /未检出问题/);
  assert.equal(await q(".score-num").innerText(), "100");
  assert.equal(await q(".comment-input textarea").inputValue(), "应保留这段意见");
  await shot("empty");
  await go("error", true);
  assert.match(await q(".qc-status").innerText(), /加载失败/);
  assert(await q(".archive-btn").isDisabled());
  await go("draft");
  assert.equal(await page.getByRole("button", { name: /发起.*分析/ }).count(), 1);
  assert.equal(await page.getByRole("button", { name: "AI 助手" }).count(), 1);
  await go("report-error");
  assert.match(await q(".state-title").innerText(), /加载失败/);
  assert.equal(await q(".primary-cta").count(), 0);
  mode("normal");
  await click(".state-box button");
  await q(".overview-metrics").waitFor();
  await click(".summary-toggle");
  assert.equal((await q(".doc-block .prose-text").first().innerText()).trim(), report.summary);
  await click(".lookup-list + button");
  assert.equal(await q(".lookup-row").count(), 7);
  await click(".lookup-list li:last-child button");
  assert.equal(await q(".doc-mark.is-active").innerText(), "0.86 ng/mL");
  await go("missing");
  assert.equal(await q(".metric-unknown").count(), 2);
  await go("zero", true);
  assert.equal(await q(".score-num").innerText(), "0");
  await go("conflict", true);
  await q(".comment-input textarea").fill("验证拒绝归档");
  await click(".archive-btn");
  await click(".el-message-box .el-button--primary");
  await active(2);
  assert(await q(".archive-btn").isDisabled());
  assert.equal(await q(".comment-input textarea").inputValue(), "验证拒绝归档");
  list[0].handleStatus = "OPEN";
  mode("error");
  await click(".qc-btn-confirm");
  await q(".qc-status").waitFor();
  assert(await q(".archive-btn").isDisabled());
  await active(null);
  mode("normal");
  await click(".qc-status button");
  await q(".qc-done-state").waitFor();
  await active(null);
  assert.match(await q(".qc-tab.active").innerText(), /严重/);
  await tab(1);
  await active(1);
  Object.assign(list[0], ev("家族史"));
  list[1].handleStatus = "OPEN";
  // 旧版偏移仍在范围内却指向别处，应使用唯一的逐字引文定位。
  list[1].startOffset = 0;
  list[1].endOffset = 4;
  await go("normal", true);
  await active(2);
  list[1].endOffset = rawContent.length + 100;
  delete list[1].evidenceQuote;
  await go("normal", true);
  await active(2);
  await row(1);
  await active(1);
  await row(2);
  await row(1);
  await row(2);
  await active(2);
  await go("draft");
  await click(".primary-cta");
  await q(".state-box button").waitFor();
  assert.match(await q(".state-title").innerText(), /加载失败/);
  mode("normal");
  await click(".state-box button");
  await q(".overview-metrics").waitFor();
  assert.equal(calls.filter((x) => x === "trigger").length, 1);
  mode("missing");
  await page.goto("http://medai.test/reports");
  await page.evaluate(() => window.print = () => {
  });
  await page.locator(".row-more").first().click();
  await page.getByText("打印 PDF", { exact: true }).first().click();
  await q(".print-report-area").waitFor({ state: "attached" });
  assert.match(await q(".print-report-area").textContent(), /暂无评分/);
  assert.match(await q(".print-report-area").textContent(), /暂无质控数据/);
  if (width === 1366) await verifyNavigation(page, mode);
  console.log(width, "PASS");
}

/** 验证工作台跳转、报告归属、预览失效、版本冲突与复核写入前置条件。 */
async function verifyNavigation(page, mode) {
  const q = selector => page.locator(selector);
  const visit = path => page.goto("http://medai.test" + path);
  const recordsQuery = async selector => {
    const [req] = await Promise.all([
      page.waitForRequest(req => new URL(req.url()).pathname === "/api/records"),
      q(selector).click()
    ]);
    return new URL(req.url()).searchParams;
  };
  mode("normal");
  for (const [selector, key, value] of [
    [".metric-item:nth-child(2)", "status", "PENDING_REVIEW"],
    [".legend-row:first-child", "riskLevel", "HIGH"]
  ]) {
    await visit("/workbench");
    assert.equal((await recordsQuery(selector)).get(key), value);
    assert.equal((await recordsQuery(".filter-bar button:has-text('重置')")).has(key), false);
    assert.equal(new URL(page.url()).searchParams.has(key), false);
  }
  await visit("/records/1/analysis?reportId=4");
  await q(".state-center[role=alert]").waitFor();
  assert.equal(await q(".primary-cta").count(), 0);
  assert(!((await q("body").innerText()).includes("另一份病历")));
  await visit("/records/1/analysis?reportId=3");
  const preview = async () => {
    await q(".icon-more-btn").click();
    await page.getByText("脱敏预览", { exact: true }).click();
  };
  await preview();
  await q(".preview-text-box").waitFor();
  await page.keyboard.press("Escape");
  await q(".preview-dialog-body").waitFor({ state: "hidden" });
  mode("preview-error");
  await preview();
  await q(".preview-dialog-body [role=alert]").waitFor();
  assert.equal(await q(".preview-text-box").count(), 0);
  mode("draft");
  await visit("/records/1/analysis");
  await q(".primary-cta:enabled").waitFor();
  mode("version-conflict");
  await q(".primary-cta").click();
  await q(".overview-metrics").waitFor();
  assert.equal(await q(".el-message-box").count(), 0);
  mode("record-error");
  await visit("/reports/3/review");
  await q(".el-result").waitFor();
  assert.equal(await q(".archive-btn,.qc-btn").count(), 0);
  mode("normal");
  await q(".el-result .el-button--primary").click();
  await q(".qc-btn-confirm").waitFor();
  mode("archived-elsewhere");
  await q(".qc-btn-confirm").click();
  await q(".comment-input textarea:disabled").waitFor();
  assert.equal(await q(".comment-input textarea").inputValue(), "其他页面已归档");
  assert.equal(await q(".qc-btn").count(), 0);
}
