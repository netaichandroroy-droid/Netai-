// Rangpur Depot (Rafiqul Islam) Web Portal
// Connects directly with:
// 1) Android Backup JSON (rafiqul-hisab-full-backup.json)
// 2) Live Firestore database (ai-studio-android-netai-92aa74e2-c10a-482b-81c2-418438246a54) via Google Sign-In
// 3) Android Deep Links (hisabkhata://login & https://netaichandroroy-droid.github.io/Netai-/?member=CODE)

const GITHUB_OWNER = "netaichandroroy-droid";
const GITHUB_REPO = "Netai-";
const WEBSITE_BASE_URL = `https://${GITHUB_OWNER}.github.io/${GITHUB_REPO}/`;
const RELEASES_API_URL = `https://api.github.com/repos/${GITHUB_OWNER}/${GITHUB_REPO}/releases?per_page=10`;
const DEFAULT_RAW_APK_URL = `https://github.com/${GITHUB_OWNER}/${GITHUB_REPO}/raw/main/apk/Rafiqul-Islam.apk`;
const RELEASES_PAGE_URL = `https://github.com/${GITHUB_OWNER}/${GITHUB_REPO}/releases`;
const MIN_SHARED_KEYSTORE_BUILD = 28;

// Public Firebase Web client configuration for project gen-lang-client-0295774042
const FIREBASE_WEB_CONFIG = {
  apiKey: atob("QUl6YVN5QUt2X19maGFvTmdiMFJWZUYxOVk5MHRfcWFxNklwS3gw"),
  authDomain: "gen-lang-client-0295774042.firebaseapp.com",
  projectId: "gen-lang-client-0295774042",
  storageBucket: "gen-lang-client-0295774042.firebasestorage.app",
  messagingSenderId: "634436296331",
  appId: "1:634436296331:web:5f746335c0f3b1e577be8e"
};
const FIRESTORE_DATABASE_ID = "ai-studio-android-netai-92aa74e2-c10a-482b-81c2-418438246a54";

const STORAGE_STATE_KEY = "rangpur_depot_web_state_v1";
const STORAGE_SESSION_KEY = "rangpur_depot_web_session_v1";
const STORAGE_VIEW_MODE_KEY = "rangpur_depot_view_mode_v1";

const DEFAULT_STATE = {
  transactions: [],
  members: [],
  memberTakaJoma: [],
  monthlySales: [],
  onlinePaymentConfig: { isOnlinePaymentEnabled: true, accounts: [] },
  memberAppDownloadUrl: WEBSITE_BASE_URL,
  adminAuth: {
    loginId: "rangpur",
    passwordHash: "",
    defaultPassword: true
  }
};

let appState = loadSavedState();
let activeSession = loadSavedSession();
let cloudSdk = null;
let cloudUid = null;
let unsubscribers = [];
let deferredInstallPrompt = null;

const el = (id) => document.getElementById(id);

function todayIso() {
  const d = new Date();
  const y = d.getFullYear();
  const m = String(d.getMonth() + 1).padStart(2, "0");
  const day = String(d.getDate()).padStart(2, "0");
  return `${y}-${m}-${day}`;
}

function currentYearMonth() {
  return todayIso().slice(0, 7);
}

function formatTaka(val) {
  const num = Number(val) || 0;
  return "৳" + Math.round(num).toLocaleString("en-IN");
}

function loadSavedState() {
  try {
    const raw = localStorage.getItem(STORAGE_STATE_KEY);
    if (!raw) return structuredClone(DEFAULT_STATE);
    const parsed = JSON.parse(raw);
    return {
      ...structuredClone(DEFAULT_STATE),
      ...parsed,
      adminAuth: {
        ...DEFAULT_STATE.adminAuth,
        ...(parsed.adminAuth || {})
      }
    };
  } catch {
    return structuredClone(DEFAULT_STATE);
  }
}

function saveState() {
  try {
    localStorage.setItem(STORAGE_STATE_KEY, JSON.stringify(appState));
  } catch {
    // Ignore storage quota errors cleanly
  }
}

function loadSavedSession() {
  try {
    const raw = localStorage.getItem(STORAGE_SESSION_KEY);
    if (raw) {
      const parsed = JSON.parse(raw);
      if (parsed && parsed.role) return parsed;
    }
  } catch {
    // Ignore storage read errors
  }
  return { role: "admin", loginId: "rangpur" };
}

function saveSession(session) {
  activeSession = session || { role: "admin", loginId: "rangpur" };
  try {
    localStorage.setItem(STORAGE_SESSION_KEY, JSON.stringify(activeSession));
  } catch {
    // Ignore storage errors cleanly
  }
}

function buildAppLaunchUri(memberCode = "") {
  const clean = (memberCode || "").trim();
  return clean ? `hisabkhata://login?member=${encodeURIComponent(clean)}` : "hisabkhata://login";
}

function buildWebsiteMemberUrl(memberCode = "") {
  const clean = (memberCode || "").trim();
  return clean ? `${WEBSITE_BASE_URL}?member=${encodeURIComponent(clean)}` : WEBSITE_BASE_URL;
}

async function resolveLatestApkRelease() {
  const badge = el("apkVersionBadge");
  const links = [el("downloadApkTopBtn"), el("downloadApkHeroBtn"), el("downloadApkLinkTabBtn")].filter(Boolean);
  try {
    const res = await fetch(RELEASES_API_URL, { headers: { Accept: "application/vnd.github+json" } });
    if (!res.ok) throw new Error(`HTTP ${res.status}`);
    const list = await res.json();
    const compatible = (Array.isArray(list) ? list : [])
      .filter((r) => !r.draft && Array.isArray(r.assets))
      .map((r) => {
        const apkAsset = r.assets.find((a) => String(a.name || "").toLowerCase().endsWith(".apk"));
        const match = String(r.tag_name || "").match(/(?:^|[-_])b(\d+)/i);
        const buildCode = match ? Number.parseInt(match[1], 10) : 0;
        return { r, apkAsset, buildCode };
      })
      .filter((item) => item.apkAsset && item.buildCode >= MIN_SHARED_KEYSTORE_BUILD)
      .sort((a, b) => b.buildCode - a.buildCode);

    if (compatible.length > 0) {
      const top = compatible[0];
      badge.textContent = `Latest APK: ${top.r.tag_name}`;
      links.forEach((a) => {
        a.href = top.apkAsset.browser_download_url;
      });
    } else {
      badge.textContent = "Latest APK: v1.0.30 (Build 30)";
      links.forEach((a) => {
        a.href = DEFAULT_RAW_APK_URL;
      });
    }
  } catch {
    badge.textContent = "Android APK Ready (v1.0.30)";
    links.forEach((a) => {
      a.href = DEFAULT_RAW_APK_URL;
    });
  }
}

let initialMemberCodeParam = "";

function handleQueryParams() {
  const params = new URLSearchParams(window.location.search);
  const memberCode = (params.get("member") || "").trim();
  initialMemberCodeParam = memberCode;
  const appUri = buildAppLaunchUri(memberCode);
  el("openAppDeepLinkBtn").href = appUri;
  el("openAppHeroBtn").href = appUri;

  if (memberCode) {
    const banner = el("memberDeepLinkBanner");
    banner.textContent = `Member link detected for "${memberCode}". You can browse the portal directly or tap "Launch Mobile App".`;
    banner.classList.remove("hidden");
  }
}

function normalizeDesig(desig = "") {
  return String(desig || "").replace(/[_-]+/g, " ").trim().toUpperCase();
}

function isAsmDesignation(desig = "") {
  const d = normalizeDesig(desig);
  return /\b(A\.?S\.?M|SR\.?\s*ASM|AREA\s*SALES\s*MANAGER|ASSISTANT\s*SALES\s*MANAGER)\b/.test(d);
}

function isRscDesignation(desig = "") {
  const d = normalizeDesig(desig);
  return /\b(R\.?S\.?C|SALES\s*COORDINATOR)\b/.test(d);
}

function isRsmDesignation(desig = "") {
  const d = normalizeDesig(desig);
  if (!d || isRscDesignation(d)) return false;
  return /\b(R\.?S\.?M|R\.?M|REGION(?:AL)?\s*(?:SALES\s*)?MANAGER)\b/.test(d);
}

function isAmDesignation(desig = "") {
  const d = normalizeDesig(desig);
  if (!d || isAsmDesignation(d)) return false;
  return /\b(A\.?M|SR\.?\s*AM|AREA\s*MANAGER)\b/.test(d);
}

function isMpoDesignation(desig = "") {
  const d = normalizeDesig(desig);
  return /\b(M\.?P\.?O|SR\.?\s*MPO|MEDICAL\s*PROMOTION)\b/.test(d);
}

function rankDesignation(desig = "") {
  if (isMpoDesignation(desig)) return 1;
  if (isAmDesignation(desig)) return 2;
  if (isAsmDesignation(desig)) return 3;
  if (isRscDesignation(desig)) return 3;
  if (isRsmDesignation(desig)) return 4;
  return 5;
}

function isDaOrDeliveryManDesignation(desig = "") {
  const d = String(desig || "").replace(/[_-]+/g, " ").trim();
  if (!d) return false;
  return /\b(d\.?a|delivery\s*(?:man|assistant)|deliveryman)\b/i.test(d);
}

function isPrivilegedCollectorMember(member) {
  if (!member) return false;
  const d = String(member.designation || "").replace(/[_-]+/g, " ").trim();
  if (!d) return false;
  return isDaOrDeliveryManDesignation(d) || isAmDesignation(d) || isAsmDesignation(d) || isRscDesignation(d) || isRsmDesignation(d);
}

function normKey(v = "") {
  return String(v || "").trim().replace(/\s+/g, " ").toLowerCase();
}

// Mirrors Android AM -> MPOs grouped by Area, AM below their MPOs, ASM/RSM by Depot at bottom with team totals
function buildOrderedTeamRows(selectedMonth) {
  const members = (appState.members || []).filter(
    (m) =>
      m.isActive !== false &&
      m.active !== false &&
      String(m.memberCategory || "").trim().toLowerCase() !== "distribution"
  );
  const salesMap = new Map();
  let totalAllMpoSalesTpVat = 0;

  for (const s of appState.monthlySales || []) {
    if (selectedMonth && s.yearMonth !== selectedMonth) continue;
    const codeKey = normKey(s.code);
    const nameKey = normKey(s.name);
    const primaryKey = codeKey || nameKey;
    if (!primaryKey) continue;
    const prev = salesMap.get(primaryKey) || { tp: 0, tpVat: 0 };
    prev.tp += Number(s.tpSales) || 0;
    prev.tpVat += Number(s.tpPlusVat) || 0;
    salesMap.set(primaryKey, prev);
    if (codeKey && nameKey && nameKey !== codeKey) {
      salesMap.set(nameKey, prev);
    }
  }

  const salesMemberIds = new Set(members.map((m) => m.id).filter(Boolean));
  const depositByMemberId = new Map();
  const depositByFallbackCode = new Map();
  for (const dep of appState.memberTakaJoma || []) {
    if ((dep.approvalStatus || "APPROVED").toUpperCase() !== "APPROVED") continue;
    if (selectedMonth && !(dep.date || "").startsWith(selectedMonth)) continue;
    const amt = Number(dep.amount) || 0;
    const depMemberId = String(dep.memberId || "").trim();
    const depCodeKey = normKey(dep.code);
    if (depMemberId && depMemberId !== "admin_manual" && salesMemberIds.has(depMemberId)) {
      depositByMemberId.set(depMemberId, (depositByMemberId.get(depMemberId) || 0) + amt);
    } else if (depCodeKey) {
      depositByFallbackCode.set(depCodeKey, (depositByFallbackCode.get(depCodeKey) || 0) + amt);
    }
  }

  const computeBaseMetrics = (m) => {
    const codeKey = normKey(m.code);
    const nameKey = normKey(m.name);
    const sales = (codeKey && salesMap.get(codeKey)) ||
      (nameKey && salesMap.get(nameKey)) ||
      { tp: 0, tpVat: Number(m.salesAmount) || 0 };
    const deposits =
      (depositByMemberId.get(m.id) || 0) +
      (codeKey ? depositByFallbackCode.get(codeKey) || 0 : 0);
    return {
      tpVat: sales.tpVat,
      deposits,
      dues: Math.max(0, sales.tpVat - deposits)
    };
  };

  const ams = members.filter((m) => isAmDesignation(m.designation));
  const mpos = members.filter((m) => isMpoDesignation(m.designation));
  const seniors = members
    .filter((m) => isAsmDesignation(m.designation) || isRscDesignation(m.designation) || isRsmDesignation(m.designation))
    .sort((a, b) => {
      const depotCmp = normKey(a.depot).localeCompare(normKey(b.depot));
      if (depotCmp !== 0) return depotCmp;
      return rankDesignation(a.designation) - rankDesignation(b.designation);
    });
  const others = members.filter(
    (m) =>
      !isAmDesignation(m.designation) &&
      !isMpoDesignation(m.designation) &&
      !isAsmDesignation(m.designation) &&
      !isRscDesignation(m.designation) &&
      !isRsmDesignation(m.designation)
  );

  // Track base metrics per non-leader member for AM/ASM/RSM team rollups
  const mpoMetricsList = mpos.map((m) => ({
    member: m,
    areaKey: normKey(m.area),
    depotKey: normKey(m.depot),
    ...computeBaseMetrics(m)
  }));
  totalAllMpoSalesTpVat = mpoMetricsList.reduce((acc, item) => acc + item.tpVat, 0);

  const usedIds = new Set();
  const enriched = [];

  for (const am of ams) {
    const amArea = normKey(am.area);
    const amDepot = normKey(am.depot);
    const teamMpos = mpos
      .filter((m) => {
        if (usedIds.has(m.id)) return false;
        const mArea = normKey(m.area);
        const areaMatch = amArea ? (mArea && (mArea === amArea || mArea.includes(amArea) || amArea.includes(mArea))) : false;
        if (!areaMatch) return false;
        if (amDepot && normKey(m.depot) && normKey(m.depot) !== amDepot) return false;
        return true;
      })
      .sort((a, b) => normKey(a.area).localeCompare(normKey(b.area)));

    let amTpVat = 0;
    let amDeposits = 0;
    for (const mpo of teamMpos) {
      usedIds.add(mpo.id);
      const metrics = computeBaseMetrics(mpo);
      amTpVat += metrics.tpVat;
      amDeposits += metrics.deposits;
      enriched.push({ member: mpo, roleRank: 1, ...metrics });
    }
    usedIds.add(am.id);
    const selfMetrics = computeBaseMetrics(am);
    const combinedTpVat = amTpVat > 0 ? amTpVat : selfMetrics.tpVat;
    const combinedDeposits = amDeposits + selfMetrics.deposits;
    enriched.push({
      member: am,
      roleRank: 2,
      tpVat: combinedTpVat,
      deposits: combinedDeposits,
      dues: Math.max(0, combinedTpVat - combinedDeposits)
    });
  }

  const remainingMpos = mpos
    .filter((m) => !usedIds.has(m.id))
    .sort((a, b) => normKey(a.area).localeCompare(normKey(b.area)));
  for (const mpo of [...remainingMpos, ...others]) {
    usedIds.add(mpo.id);
    enriched.push({
      member: mpo,
      roleRank: rankDesignation(mpo.designation),
      ...computeBaseMetrics(mpo)
    });
  }

  for (const leader of seniors) {
    const lDepot = normKey(leader.depot);
    const depotMpos = mpoMetricsList.filter(
      (item) => !lDepot || !item.depotKey || item.depotKey === lDepot
    );
    const scopeList = depotMpos.length > 0 ? depotMpos : mpoMetricsList;
    const teamTpVat = scopeList.reduce((acc, item) => acc + item.tpVat, 0);
    const teamDeposits = scopeList.reduce((acc, item) => acc + item.deposits, 0);
    const selfMetrics = computeBaseMetrics(leader);
    const effectiveTpVat = teamTpVat > 0 ? teamTpVat : selfMetrics.tpVat;
    const effectiveDeposits = teamDeposits + selfMetrics.deposits;
    enriched.push({
      member: leader,
      roleRank: rankDesignation(leader.designation),
      tpVat: effectiveTpVat,
      deposits: effectiveDeposits,
      dues: Math.max(0, effectiveTpVat - effectiveDeposits)
    });
  }

  return { rows: enriched, totalAllMpoSalesTpVat, mpoMetricsList };
}

function addCell(tr, text, className = "") {
  const td = document.createElement("td");
  if (className) td.className = className;
  td.textContent = text;
  tr.appendChild(td);
  return td;
}

function renderDashboard() {
  if (!activeSession || !activeSession.role) {
    activeSession = { role: "admin", loginId: "rangpur" };
  }
  el("portalSection")?.classList.remove("hidden");
  el("mobileBottomNav")?.classList.remove("hidden");

  const isAdmin = activeSession.role === "admin";
  el("sessionRoleBadge").textContent = isAdmin ? "Admin" : "Member";
  el("sessionTitle").textContent = isAdmin ? "RANGPUR DEPOT" : (activeSession.name || activeSession.memberCode);
  el("sessionSubtitle").textContent = isAdmin
    ? "Direct Computer & Mobile Workspace (No Login Required)"
    : `Member Code: ${activeSession.memberCode}`;
  el("depositActionHeader").classList.toggle("hidden", !isAdmin);
  el("adminAddMemberCard")?.classList.toggle("hidden", !isAdmin);
  el("adminAddSalesCard")?.classList.toggle("hidden", !isAdmin);

  const monthInput = el("monthFilterInput");
  if (!monthInput.value) monthInput.value = currentYearMonth();
  const salesMonthInput = el("salesMonthInput");
  if (salesMonthInput && !salesMonthInput.value) salesMonthInput.value = monthInput.value;
  const selectedMonth = monthInput.value;

  const visibleTxs = isAdmin
    ? appState.transactions
    : appState.transactions.filter((t) => (t.userId || "").includes(activeSession.memberId));

  let income = 0;
  let expense = 0;
  for (const t of visibleTxs) {
    const amt = Number(t.amount) || 0;
    if ((t.type || "").toLowerCase() === "expense") expense += amt;
    else income += amt;
  }

  const approvedDeposits = (appState.memberTakaJoma || []).filter(
    (d) => (d.approvalStatus || "APPROVED").toUpperCase() === "APPROVED"
  );
  const approvedTotal = approvedDeposits.reduce((acc, d) => acc + (Number(d.amount) || 0), 0);

  const { rows: teamRows, totalAllMpoSalesTpVat, mpoMetricsList } = buildOrderedTeamRows(selectedMonth);

  el("metricNetBalance").textContent = formatTaka(totalAllMpoSalesTpVat);
  el("metricNetSub").textContent = `Month: ${selectedMonth}`;
  el("metricLedgerBalance").textContent = formatTaka(income - expense);
  el("metricLedgerSub").textContent = `In ${formatTaka(income)} • Out ${formatTaka(expense)}`;
  el("metricApprovedDeposits").textContent = formatTaka(approvedTotal);
  el("metricDepositCount").textContent = `${approvedDeposits.length} approved slips`;
  el("metricMemberCount").textContent = String(teamRows.length);
  el("metricMonthLabel").textContent = `${appState.members.length} total members`;

  // Render Team Hierarchy Table
  const teamBody = el("teamHierarchyBody");
  teamBody.replaceChildren();
  if (teamRows.length === 0) {
    const tr = document.createElement("tr");
    const td = addCell(tr, "No team members yet. Connect Google Cloud Sync or import JSON backup.");
    td.colSpan = 7;
    teamBody.appendChild(tr);
  } else {
    for (const row of teamRows) {
      const m = row.member;
      const tr = document.createElement("tr");
      if (row.roleRank === 2) tr.className = "row-am";
      else if (row.roleRank >= 3) tr.className = "row-senior";
      addCell(tr, m.name || "-");
      addCell(tr, m.designation || "MPO");
      addCell(tr, m.code || "-");
      addCell(tr, [m.area, m.depot].filter(Boolean).join(" • ") || "-");
      addCell(tr, formatTaka(row.tpVat), "num");
      addCell(tr, formatTaka(row.deposits), "num");
      addCell(tr, formatTaka(row.dues), "num");
      teamBody.appendChild(tr);
    }
  }

  // Render Distribution Team & DA 2% Area Commission Card
  const distCard = el("distributionTeamCard");
  const distBody = el("distributionTeamBody");
  const distBadge = el("distributionTotalBadge");
  if (distCard && distBody) {
    const distMembers = (appState.members || []).filter(
      (m) =>
        m.isActive !== false &&
        m.active !== false &&
        (String(m.memberCategory || "").trim().toLowerCase() === "distribution" || isDaOrDeliveryManDesignation(m.designation))
    );
    distCard.classList.toggle("hidden", distMembers.length === 0);
    distBody.replaceChildren();
    let totalTwoPercentAll = 0;
    for (const dm of distMembers) {
      const dmArea = normKey(dm.area);
      const dmDepot = normKey(dm.depot);
      const isDa = isDaOrDeliveryManDesignation(dm.designation);
      const areaMpos = isDa && dmArea
        ? mpoMetricsList.filter((item) => {
            if (item.areaKey !== dmArea) return false;
            if (!dmDepot || !item.depotKey) return true;
            return item.depotKey === dmDepot;
          })
        : [];
      const areaSalesTpVat = areaMpos.reduce((acc, item) => acc + (Number(item.tpVat) || 0), 0);
      const twoPercent = isDa ? areaSalesTpVat * 0.02 : 0;
      totalTwoPercentAll += twoPercent;
      const tr = document.createElement("tr");
      addCell(tr, dm.name || "-");
      addCell(tr, dm.designation || "DA");
      addCell(tr, dm.code || "-");
      addCell(tr, [dm.area, dm.depot].filter(Boolean).join(" • ") || "-");
      addCell(tr, isDa ? `${formatTaka(areaSalesTpVat)} (${areaMpos.length} MPO)` : "-", "num");
      addCell(tr, isDa ? formatTaka(twoPercent) : "-", "num");
      distBody.appendChild(tr);
    }
    if (distBadge) {
      distBadge.textContent = `2%: ${formatTaka(totalTwoPercentAll)}`;
    }
  }

  // Render Transactions
  const txBody = el("transactionsBody");
  txBody.replaceChildren();
  const sortedTxs = [...visibleTxs].sort((a, b) => (b.date || "").localeCompare(a.date || ""));
  if (sortedTxs.length === 0) {
    const tr = document.createElement("tr");
    const td = addCell(tr, "No transactions recorded yet.");
    td.colSpan = 6;
    txBody.appendChild(tr);
  } else {
    for (const t of sortedTxs) {
      const tr = document.createElement("tr");
      addCell(tr, t.date || "-");
      addCell(tr, (t.type || "income").toUpperCase());
      addCell(tr, t.category || "Other");
      addCell(tr, t.account || "cash");
      addCell(tr, t.note || "-");
      addCell(tr, formatTaka(t.amount), "num");
      txBody.appendChild(tr);
    }
  }

  // Render Member Selects (Deposits, Sales & Invite Links)
  const depositMemberSelect = el("depositMemberSelect");
  const salesMemberSelect = el("salesMemberSelect");
  const inviteMemberSelect = el("inviteMemberSelect");
  const prevDepVal = depositMemberSelect.value;
  const prevSalesVal = salesMemberSelect ? salesMemberSelect.value : "";
  const prevInvVal = inviteMemberSelect.value;
  depositMemberSelect.replaceChildren();
  if (salesMemberSelect) salesMemberSelect.replaceChildren();
  inviteMemberSelect.replaceChildren();

  const allOption = document.createElement("option");
  allOption.value = "";
  allOption.textContent = "General Website & App Link";
  inviteMemberSelect.appendChild(allOption);

  const activeMemberObj = !isAdmin
    ? (appState.members || []).find((m) => m.id === activeSession.memberId)
    : null;
  const salesMembersForDeposit = (appState.members || []).filter(
    (m) => String(m.memberCategory || "").trim().toLowerCase() !== "distribution"
  );
  const selectableForDeposits = salesMembersForDeposit.length > 0 ? salesMembersForDeposit : (appState.members || []);
  const selectableForSales = salesMembersForDeposit;
  const selectableForInvites = appState.members || [];

  if (selectableForDeposits.length === 0) {
    const opt = document.createElement("option");
    opt.value = isAdmin ? "admin_manual" : (activeSession.memberId || "member");
    opt.textContent = isAdmin ? "Admin Manual Entry" : (activeSession.name || "Self");
    depositMemberSelect.appendChild(opt);
  } else {
    const orderedDepositMembers = [...selectableForDeposits].sort(
      (a, b) => rankDesignation(a.designation) - rankDesignation(b.designation)
    );
    for (const m of orderedDepositMembers) {
      const opt1 = document.createElement("option");
      opt1.value = m.id;
      opt1.textContent = `${m.code ? `${m.code} • ` : ""}${m.name} (${m.designation || "Member"})`;
      depositMemberSelect.appendChild(opt1);
    }
  }
  if (salesMemberSelect) {
    const orderedSalesMembers = [...selectableForSales].sort(
      (a, b) => rankDesignation(a.designation) - rankDesignation(b.designation)
    );
    for (const m of orderedSalesMembers) {
      const optSales = document.createElement("option");
      optSales.value = m.id;
      optSales.textContent = `${m.name} (${m.code || m.designation || "MPO"})`;
      salesMemberSelect.appendChild(optSales);
    }
  }
  for (const m of selectableForInvites) {
    const opt2 = document.createElement("option");
    opt2.value = m.code || "";
    opt2.textContent = `${m.name} (${m.code || "-"})`;
    inviteMemberSelect.appendChild(opt2);
  }

  if (prevDepVal && selectableForDeposits.some((m) => m.id === prevDepVal)) {
    depositMemberSelect.value = prevDepVal;
  } else if (initialMemberCodeParam) {
    const queryMatched = selectableForDeposits.find(
      (m) => normKey(m.code) === normKey(initialMemberCodeParam)
    );
    if (queryMatched) depositMemberSelect.value = queryMatched.id;
  } else if (!isAdmin && activeSession.memberId && !isDaOrDeliveryManDesignation(activeMemberObj?.designation)) {
    const selfExists = selectableForDeposits.some((m) => m.id === activeSession.memberId);
    if (selfExists) depositMemberSelect.value = activeSession.memberId;
  }
  if (salesMemberSelect && prevSalesVal && selectableForSales.some((m) => m.id === prevSalesVal)) {
    salesMemberSelect.value = prevSalesVal;
  }
  if (prevInvVal) {
    inviteMemberSelect.value = prevInvVal;
  } else if (initialMemberCodeParam) {
    const matchedInvite = selectableForInvites.find(
      (m) => normKey(m.code) === normKey(initialMemberCodeParam)
    );
    if (matchedInvite) inviteMemberSelect.value = matchedInvite.code || "";
  }
  updateGeneratedLinks();

  // Render Deposits Table
  const depositsBody = el("depositsBody");
  depositsBody.replaceChildren();
  const activeCodeLower = (activeSession.memberCode || "").trim().toLowerCase();
  const visibleDeposits = isAdmin
    ? appState.memberTakaJoma
    : appState.memberTakaJoma.filter(
        (d) =>
          d.memberId === activeSession.memberId ||
          ((!d.memberId || d.memberId === "admin_manual") &&
            activeCodeLower &&
            (d.code || "").trim().toLowerCase() === activeCodeLower)
      );

  if (visibleDeposits.length === 0) {
    const tr = document.createElement("tr");
    const td = addCell(tr, "No Taka Joma slips submitted yet.");
    td.colSpan = isAdmin ? 6 : 5;
    depositsBody.appendChild(tr);
  } else {
    for (const dep of [...visibleDeposits].reverse()) {
      const tr = document.createElement("tr");
      addCell(tr, dep.date || "-");
      addCell(tr, `${dep.name || "-"} ${dep.code ? `(${dep.code})` : ""}`);
      addCell(tr, dep.bankName || "-");
      const status = (dep.approvalStatus || "APPROVED").toUpperCase();
      addCell(tr, status);
      addCell(tr, formatTaka(dep.amount), "num");
      if (isAdmin) {
        const actionTd = document.createElement("td");
        if (status === "PENDING") {
          const approveBtn = document.createElement("button");
          approveBtn.type = "button";
          approveBtn.className = "btn btn-emerald btn-sm";
          approveBtn.textContent = "Approve";
          approveBtn.addEventListener("click", () => updateDepositStatus(dep.id, "APPROVED"));
          actionTd.appendChild(approveBtn);
        } else {
          actionTd.textContent = "Done";
        }
        tr.appendChild(actionTd);
      }
      depositsBody.appendChild(tr);
    }
  }

  // Render Monthly Sales
  const salesBody = el("salesBody");
  salesBody.replaceChildren();
  const filteredSales = (appState.monthlySales || []).filter(
    (s) => !selectedMonth || s.yearMonth === selectedMonth
  );
  const salesTotal = filteredSales.reduce((acc, s) => acc + (Number(s.tpPlusVat) || 0), 0);
  el("salesMonthTotalBadge").textContent = formatTaka(salesTotal);

  if (filteredSales.length === 0) {
    const tr = document.createElement("tr");
    const td = addCell(tr, `No monthly sales found for ${selectedMonth}.`);
    td.colSpan = 5;
    salesBody.appendChild(tr);
  } else {
    for (const s of filteredSales) {
      const tr = document.createElement("tr");
      addCell(tr, s.yearMonth || "-");
      addCell(tr, s.code || "-");
      addCell(tr, s.name || "-");
      addCell(tr, formatTaka(s.tpSales), "num");
      addCell(tr, formatTaka(s.tpPlusVat), "num");
      salesBody.appendChild(tr);
    }
  }
}

function updateGeneratedLinks() {
  const code = el("inviteMemberSelect")?.value || "";
  const webUrl = buildWebsiteMemberUrl(code);
  const appUri = buildAppLaunchUri(code);
  const urlInput = el("generatedInviteUrl");
  const launchBtn = el("launchGeneratedAppLink");
  if (urlInput) urlInput.value = webUrl;
  if (launchBtn) launchBtn.href = appUri;
}

async function updateDepositStatus(id, nextStatus) {
  appState.memberTakaJoma = appState.memberTakaJoma.map((d) =>
    d.id === id ? { ...d, approvalStatus: nextStatus, reviewedAtMs: Date.now() } : d
  );
  saveState();
  renderDashboard();

  if (cloudSdk && cloudUid) {
    try {
      const docRef = cloudSdk.doc(cloudSdk.db, "users", cloudUid, "takaJoma", id);
      await cloudSdk.updateDoc(docRef, {
        approvalStatus: nextStatus,
        reviewedAtMs: Date.now(),
        updatedAt: cloudSdk.serverTimestamp()
      });
    } catch (err) {
      showCloudError(err?.message || "Could not sync deposit approval to cloud.");
    }
  }
}

function showCloudError(msg) {
  const box = el("cloudErrorBox");
  if (!msg) {
    box.textContent = "";
    box.classList.add("hidden");
    return;
  }
  box.textContent = msg;
  box.classList.remove("hidden");
}

function setCloudUiConnected(user) {
  const pill = el("cloudStatusPill");
  const desc = el("cloudStatusText");
  const signInBtn = el("googleCloudSignInBtn");
  const refreshBtn = el("googleCloudRefreshBtn");
  const signOutBtn = el("googleCloudSignOutBtn");

  if (user) {
    pill.textContent = "Cloud Connected";
    pill.className = "pill pill-emerald";
    desc.textContent = `Live synced with ${user.email || "Google Account"}. Changes sync between Android & Website.`;
    signInBtn.classList.add("hidden");
    refreshBtn.classList.remove("hidden");
    signOutBtn.classList.remove("hidden");
  } else {
    pill.textContent = "Local Mode";
    pill.className = "pill pill-muted";
    desc.textContent = "Connect Google Sign-In to sync live with Android, or import your rafiqul-hisab-full-backup.json.";
    signInBtn.classList.remove("hidden");
    refreshBtn.classList.add("hidden");
    signOutBtn.classList.add("hidden");
  }
}

async function ensureCloudSdk() {
  if (cloudSdk) return cloudSdk;
  const appMod = await import("https://www.gstatic.com/firebasejs/10.14.1/firebase-app.js");
  const authMod = await import("https://www.gstatic.com/firebasejs/10.14.1/firebase-auth.js");
  const fsMod = await import("https://www.gstatic.com/firebasejs/10.14.1/firebase-firestore.js");

  const app = appMod.getApps().length ? appMod.getApps()[0] : appMod.initializeApp(FIREBASE_WEB_CONFIG);
  const auth = authMod.getAuth(app);
  const db = fsMod.getFirestore(app, FIRESTORE_DATABASE_ID);

  cloudSdk = {
    auth,
    db,
    GoogleAuthProvider: authMod.GoogleAuthProvider,
    signInWithPopup: authMod.signInWithPopup,
    signOut: authMod.signOut,
    onAuthStateChanged: authMod.onAuthStateChanged,
    collection: fsMod.collection,
    doc: fsMod.doc,
    setDoc: fsMod.setDoc,
    updateDoc: fsMod.updateDoc,
    onSnapshot: fsMod.onSnapshot,
    serverTimestamp: fsMod.serverTimestamp
  };

  cloudSdk.onAuthStateChanged(auth, (user) => {
    cloudUid = user ? user.uid : null;
    setCloudUiConnected(user);
    attachCloudListeners(cloudUid);
  });

  return cloudSdk;
}

function detachCloudListeners() {
  unsubscribers.forEach((fn) => {
    try {
      fn();
    } catch {
      // Ignore cleanup error
    }
  });
  unsubscribers = [];
}

function attachCloudListeners(uid) {
  detachCloudListeners();
  if (!uid || !cloudSdk) return;

  const bindCollection = (colName, applyDocs) => {
    const colRef = cloudSdk.collection(cloudSdk.db, "users", uid, colName);
    const unsub = cloudSdk.onSnapshot(
      colRef,
      (snap) => {
        const docs = snap.docs.map((d) => ({ id: d.id, ...d.data() }));
        applyDocs(docs);
        saveState();
        renderDashboard();
      },
      (err) => {
        showCloudError(`Cloud sync error (${colName}): ${err.message}`);
      }
    );
    unsubscribers.push(unsub);
  };

  bindCollection("transactions", (docs) => {
    appState.transactions = docs;
  });
  bindCollection("members", (docs) => {
    appState.members = docs;
  });
  bindCollection("takaJoma", (docs) => {
    appState.memberTakaJoma = docs;
  });
  bindCollection("monthlySales", (docs) => {
    appState.monthlySales = docs;
  });
  bindCollection("appConfig", (docs) => {
    const authDoc = docs.find((d) => d.id === "admin_auth");
    if (authDoc && authDoc.loginId && authDoc.passwordHash) {
      appState.adminAuth = {
        loginId: authDoc.loginId,
        passwordHash: authDoc.passwordHash,
        defaultPassword: Boolean(authDoc.defaultPassword)
      };
    }
    const linkDoc = docs.find((d) => d.id === "member_app_link");
    if (linkDoc && typeof linkDoc.downloadUrl === "string" && linkDoc.downloadUrl.trim()) {
      appState.memberAppDownloadUrl = linkDoc.downloadUrl.trim();
    }
  });
}

function sanitizeId(raw) {
  return String(raw || "")
    .replace(/[^a-zA-Z0-9_-]/g, "_")
    .slice(0, 128) || `item_${Date.now()}`;
}

function setupEventHandlers() {
  el("txDateInput").value = todayIso();
  el("depositDateInput").value = todayIso();
  el("monthFilterInput").value = currentYearMonth();

  el("printReportBtn")?.addEventListener("click", () => window.print());
  el("monthFilterInput")?.addEventListener("change", () => renderDashboard());
  el("inviteMemberSelect")?.addEventListener("change", updateGeneratedLinks);

  el("copyInviteUrlBtn").addEventListener("click", async () => {
    const url = el("generatedInviteUrl").value;
    try {
      await navigator.clipboard.writeText(url);
      el("copyInviteUrlBtn").textContent = "Copied!";
      setTimeout(() => {
        el("copyInviteUrlBtn").textContent = "Copy";
      }, 1500);
    } catch {
      el("generatedInviteUrl").select();
    }
  });

  // Tab navigation (top desktop tabs + mobile bottom bar synced)
  const activateTab = (tabName) => {
    document.querySelectorAll(".tab-btn, .mobile-nav-btn").forEach((b) => {
      const isMatch = b.dataset.tab === tabName;
      b.classList.toggle("active", isMatch);
      if (b.hasAttribute("role")) b.setAttribute("aria-selected", String(isMatch));
    });
    document.querySelectorAll(".tab-panel").forEach((p) => p.classList.remove("active"));
    const panel = el(`tab-${tabName}`);
    if (panel) panel.classList.add("active");
  };

  document.querySelectorAll(".tab-btn, .mobile-nav-btn").forEach((btn) => {
    btn.addEventListener("click", () => activateTab(btn.dataset.tab));
  });

  // Layout mode switcher (Website vs Mobile)
  const applyLayoutMode = (mode) => {
    const isMobile = mode === "mobile";
    document.body.classList.toggle("mobile-mode", isMobile);
    document.body.classList.toggle("desktop-force", !isMobile);
    el("modeWebsiteBtn")?.classList.toggle("active", !isMobile);
    el("modeMobileBtn")?.classList.toggle("active", isMobile);
    try {
      localStorage.setItem(STORAGE_VIEW_MODE_KEY, isMobile ? "mobile" : "website");
    } catch {
      // Ignore storage errors
    }
  };
  const savedMode = (() => {
    try {
      return localStorage.getItem(STORAGE_VIEW_MODE_KEY);
    } catch {
      return null;
    }
  })();
  applyLayoutMode(savedMode || (window.innerWidth <= 600 ? "mobile" : "website"));
  el("modeWebsiteBtn")?.addEventListener("click", () => applyLayoutMode("website"));
  el("modeMobileBtn")?.addEventListener("click", () => applyLayoutMode("mobile"));

  el("memberCategoryInput")?.addEventListener("change", (e) => {
    const roleSelect = el("memberRoleInput");
    if (!roleSelect) return;
    if (e.target.value === "distribution") {
      if (["MPO", "AM", "ASM", "RSM", "SR"].includes(roleSelect.value)) {
        roleSelect.value = "DA";
      }
    } else if (["DA", "Delivery Man", "DIC", "Asst: DIC"].includes(roleSelect.value)) {
      roleSelect.value = "MPO";
    }
  });

  // Add Member (Admin)
  el("memberForm")?.addEventListener("submit", async (e) => {
    e.preventDefault();
    if (activeSession?.role !== "admin") return;
    const name = el("memberNameInput").value.trim();
    const code = el("memberCodeInput").value.trim();
    if (!name || !code) return;
    const categoryVal = (el("memberCategoryInput")?.value || "sales").trim().toLowerCase();
    const member = {
      id: `web_m_${Date.now()}`,
      name,
      designation: el("memberRoleInput").value || (categoryVal === "distribution" ? "DA" : "MPO"),
      memberCategory: categoryVal === "distribution" ? "distribution" : "sales",
      code,
      area: el("memberAreaInput").value.trim(),
      depot: el("memberDepotInput").value.trim() || "Rangpur Depot",
      phone: el("memberPhoneInput").value.trim(),
      isActive: true,
      salesAmount: 0
    };
    appState.members.push(member);
    saveState();
    el("memberNameInput").value = "";
    el("memberCodeInput").value = "";
    el("memberAreaInput").value = "";
    el("memberPhoneInput").value = "";
    renderDashboard();

    if (cloudSdk && cloudUid) {
      try {
        const docRef = cloudSdk.doc(cloudSdk.db, "users", cloudUid, "members", sanitizeId(member.id));
        await cloudSdk.setDoc(docRef, {
          userId: cloudUid,
          ...member,
          createdAt: cloudSdk.serverTimestamp(),
          updatedAt: cloudSdk.serverTimestamp()
        });
      } catch (err) {
        showCloudError(err?.message || "Saved locally; cloud member write failed.");
      }
    }
  });

  // Add Monthly Sales (Admin)
  el("salesForm")?.addEventListener("submit", async (e) => {
    e.preventDefault();
    if (activeSession?.role !== "admin") return;
    const memberId = el("salesMemberSelect").value;
    const member = (appState.members || []).find((m) => m.id === memberId);
    if (!member) return;
    const yearMonth = el("salesMonthInput").value || currentYearMonth();
    const tpSales = Number.parseFloat(el("salesTpInput").value) || 0;
    const tpPlusVat = Number.parseFloat(el("salesTpVatInput").value) || 0;
    const recordId = `web_sales_${sanitizeId(member.code || member.id)}_${yearMonth}`;
    const record = {
      id: recordId,
      yearMonth,
      code: member.code || "",
      name: member.name || "",
      tpSales,
      tpPlusVat,
      updatedAtMs: Date.now()
    };
    const idx = (appState.monthlySales || []).findIndex(
      (s) => s.yearMonth === yearMonth && ((s.code || "").toLowerCase() === (member.code || "").toLowerCase() || s.id === recordId)
    );
    if (idx >= 0) appState.monthlySales[idx] = record;
    else appState.monthlySales.push(record);
    saveState();
    el("salesTpInput").value = "";
    el("salesTpVatInput").value = "";
    renderDashboard();

    if (cloudSdk && cloudUid) {
      try {
        const docRef = cloudSdk.doc(cloudSdk.db, "users", cloudUid, "monthlySales", sanitizeId(record.id));
        await cloudSdk.setDoc(docRef, {
          userId: cloudUid,
          ...record,
          createdAt: cloudSdk.serverTimestamp(),
          updatedAt: cloudSdk.serverTimestamp()
        });
      } catch (err) {
        showCloudError(err?.message || "Saved locally; cloud sales write failed.");
      }
    }
  });

  // Add transaction
  el("txForm").addEventListener("submit", async (e) => {
    e.preventDefault();
    const amount = Number.parseFloat(el("txAmountInput").value);
    if (!Number.isFinite(amount) || amount <= 0) return;
    const tx = {
      id: `web_tx_${Date.now()}`,
      userId: activeSession?.role === "member" ? `member_${activeSession.memberId}` : "local_rafiqul",
      type: el("txTypeInput").value,
      amount,
      account: el("txAccountInput").value,
      date: el("txDateInput").value || todayIso(),
      category: el("txCategoryInput").value.trim() || "Other",
      note: el("txNoteInput").value.trim()
    };
    appState.transactions.unshift(tx);
    saveState();
    el("txAmountInput").value = "";
    el("txNoteInput").value = "";
    renderDashboard();

    if (cloudSdk && cloudUid) {
      try {
        const docRef = cloudSdk.doc(cloudSdk.db, "users", cloudUid, "transactions", sanitizeId(tx.id));
        await cloudSdk.setDoc(docRef, {
          userId: cloudUid,
          ownerScope: sanitizeId(tx.userId),
          type: tx.type,
          amount: tx.amount,
          category: tx.category.slice(0, 60),
          note: tx.note.slice(0, 200),
          date: tx.date,
          account: tx.account,
          createdAt: cloudSdk.serverTimestamp(),
          updatedAt: cloudSdk.serverTimestamp()
        });
      } catch (err) {
        showCloudError(err?.message || "Saved locally; cloud write failed.");
      }
    }
  });

  // Add deposit slip
  el("depositForm").addEventListener("submit", async (e) => {
    e.preventDefault();
    const amount = Number.parseFloat(el("depositAmountInput").value);
    if (!Number.isFinite(amount) || amount <= 0) return;
    const memberId = el("depositMemberSelect").value || "admin_manual";
    const member = (appState.members || []).find((m) => m.id === memberId);
    const isAdmin = activeSession?.role === "admin";
    const status = isAdmin ? "APPROVED" : "PENDING";
    const role = isAdmin ? "ADMIN" : "MEMBER";
    const entry = {
      id: `web_dep_${Date.now()}`,
      memberId,
      name: member?.name || activeSession?.name || "Admin Entry",
      code: member?.code || activeSession?.memberCode || "",
      depot: member?.depot || "",
      designation: member?.designation || "",
      area: member?.area || "",
      bankName: el("depositBankInput").value.trim() || "Cash",
      amount,
      date: el("depositDateInput").value || todayIso(),
      note: el("depositNoteInput").value.trim(),
      slipHash: "",
      submittedByRole: role,
      createdAtMs: Date.now(),
      approvalStatus: status,
      reviewedAtMs: isAdmin ? Date.now() : 0
    };
    appState.memberTakaJoma.push(entry);
    saveState();
    el("depositAmountInput").value = "";
    el("depositNoteInput").value = "";
    renderDashboard();

    if (cloudSdk && cloudUid) {
      try {
        const docRef = cloudSdk.doc(cloudSdk.db, "users", cloudUid, "takaJoma", sanitizeId(entry.id));
        await cloudSdk.setDoc(docRef, {
          userId: cloudUid,
          memberId: entry.memberId,
          name: entry.name,
          code: entry.code,
          depot: entry.depot,
          designation: entry.designation,
          area: entry.area,
          bankName: entry.bankName,
          amount: entry.amount,
          date: entry.date,
          note: entry.note,
          slipHash: "",
          submittedByRole: role,
          clientCreatedAtMs: entry.createdAtMs,
          approvalStatus: status,
          reviewedAtMs: entry.reviewedAtMs,
          createdAt: cloudSdk.serverTimestamp(),
          updatedAt: cloudSdk.serverTimestamp()
        });
      } catch (err) {
        showCloudError(err?.message || "Saved locally; cloud deposit write failed.");
      }
    }
  });

  // Import JSON backup
  el("backupJsonInput").addEventListener("change", async (e) => {
    const file = e.target.files?.[0];
    if (!file) return;
    showCloudError("");
    try {
      const text = await file.text();
      const parsed = JSON.parse(text);
      if (Array.isArray(parsed)) {
        appState.transactions = parsed;
      } else if (parsed && typeof parsed === "object") {
        appState.transactions = Array.isArray(parsed.transactions) ? parsed.transactions : [];
        appState.members = Array.isArray(parsed.members) ? parsed.members : [];
        appState.memberTakaJoma = Array.isArray(parsed.memberTakaJoma) ? parsed.memberTakaJoma : [];
        appState.monthlySales = Array.isArray(parsed.monthlySales) ? parsed.monthlySales : [];
        if (parsed.onlinePaymentConfig) appState.onlinePaymentConfig = parsed.onlinePaymentConfig;
        if (parsed.memberAppDownloadUrl) appState.memberAppDownloadUrl = parsed.memberAppDownloadUrl;
      }
      saveState();
      renderDashboard();
    } catch {
      showCloudError("Could not read JSON backup file. Please select a valid backup JSON.");
    } finally {
      e.target.value = "";
    }
  });

  // Export JSON backup compatible with Android Restore
  el("exportJsonBtn").addEventListener("click", () => {
    const payload = {
      formatVersion: 2,
      exportedAtMs: Date.now(),
      transactions: appState.transactions,
      members: appState.members,
      memberTakaJoma: appState.memberTakaJoma,
      monthlySales: appState.monthlySales,
      onlinePaymentConfig: appState.onlinePaymentConfig,
      memberAppDownloadUrl: appState.memberAppDownloadUrl || WEBSITE_BASE_URL
    };
    const blob = new Blob([JSON.stringify(payload, null, 2)], { type: "application/json" });
    const a = document.createElement("a");
    a.href = URL.createObjectURL(blob);
    a.download = "rafiqul-hisab-full-backup.json";
    a.click();
    URL.revokeObjectURL(a.href);
  });

  // Export CSV
  el("exportCsvBtn").addEventListener("click", () => {
    const rows = [["Date", "Type", "Category", "Account", "Note", "Amount"]];
    for (const t of appState.transactions) {
      rows.push([t.date || "", t.type || "", t.category || "", t.account || "", t.note || "", String(t.amount || 0)]);
    }
    const csv = "\uFEFF" + rows.map((r) => r.map((v) => `"${String(v).replaceAll('"', '""')}"`).join(",")).join("\n");
    const blob = new Blob([csv], { type: "text/csv;charset=utf-8;" });
    const a = document.createElement("a");
    a.href = URL.createObjectURL(blob);
    a.download = `rangpur-depot-ledger-${todayIso()}.csv`;
    a.click();
    URL.revokeObjectURL(a.href);
  });

  // Google Cloud Sync buttons
  el("googleCloudSignInBtn").addEventListener("click", async () => {
    showCloudError("");
    if (window.location.hostname === "appassets.local") {
      showCloudError("Using Built-in Android Portal — changes are synced from your mobile app. Open the live website in Chrome for Google Cloud Sync.");
      return;
    }
    try {
      const sdk = await ensureCloudSdk();
      const provider = new sdk.GoogleAuthProvider();
      await sdk.signInWithPopup(sdk.auth, provider);
    } catch (err) {
      const code = err?.code || "";
      if (code === "auth/unauthorized-domain") {
        showCloudError(
          `Add "${window.location.hostname}" under Firebase Console -> Authentication -> Settings -> Authorized domains to enable live Google Cloud Sync on this host (or use JSON Backup Import above).`
        );
      } else {
        showCloudError(err?.message || "Google Cloud Sign-In failed. You can still use JSON Backup Import.");
      }
    }
  });

  el("googleCloudRefreshBtn").addEventListener("click", () => {
    if (cloudUid) attachCloudListeners(cloudUid);
  });

  el("googleCloudSignOutBtn").addEventListener("click", async () => {
    if (!cloudSdk) return;
    detachCloudListeners();
    await cloudSdk.signOut(cloudSdk.auth);
  });

  // PWA Install Prompt
  const installBtn = el("installPwaBtn");
  window.addEventListener("beforeinstallprompt", (e) => {
    e.preventDefault();
    deferredInstallPrompt = e;
    installBtn?.classList.remove("hidden");
  });
  installBtn?.addEventListener("click", async () => {
    if (!deferredInstallPrompt) return;
    deferredInstallPrompt.prompt();
    try {
      await deferredInstallPrompt.userChoice;
    } catch {
      // Ignore prompt cancellation
    }
    deferredInstallPrompt = null;
    installBtn.classList.add("hidden");
  });
}

function registerPwaServiceWorker() {
  const host = window.location.hostname;
  if (host === "appassets.local") return;
  if ("serviceWorker" in navigator && (window.location.protocol === "https:" || host === "localhost")) {
    navigator.serviceWorker.register("./sw.js").catch(() => {});
  }
}

window.__hisabSetLayoutMode = function setLayoutModeFromAndroid(mode) {
  const isMobile = mode === "mobile";
  document.body.classList.toggle("mobile-mode", isMobile);
  document.body.classList.toggle("desktop-force", !isMobile);
  el("modeWebsiteBtn")?.classList.toggle("active", !isMobile);
  el("modeMobileBtn")?.classList.toggle("active", isMobile);
};

// Direct sync bridge when running in Website Mode inside the Android Mobile App
window.__hisabHydrateFromAndroid = function hydrateFromAndroid(payload) {
  if (!payload || typeof payload !== "object") return;
  if (Array.isArray(payload.transactions)) appState.transactions = payload.transactions;
  if (Array.isArray(payload.members)) appState.members = payload.members;
  if (Array.isArray(payload.memberTakaJoma)) appState.memberTakaJoma = payload.memberTakaJoma;
  if (Array.isArray(payload.monthlySales)) appState.monthlySales = payload.monthlySales;
  if (payload.adminAuth && typeof payload.adminAuth === "object") {
    appState.adminAuth = { ...appState.adminAuth, ...payload.adminAuth };
  }
  if (payload.session && typeof payload.session === "object") {
    saveSession(payload.session);
  }
  saveState();
  if (typeof payload.preferMobileLayout === "boolean") {
    window.__hisabSetLayoutMode(payload.preferMobileLayout ? "mobile" : "website");
  }
  renderDashboard();
};

handleQueryParams();
setupEventHandlers();
registerPwaServiceWorker();
resolveLatestApkRelease();
renderDashboard();
