document.addEventListener("DOMContentLoaded", function () {
  const HISTORY_STORAGE_KEY = "lingoprep_interview_history_v1";
  const listEl = document.getElementById("ivHistoryList");
  const summaryEl = document.getElementById("ivHistorySummary");
  if (!listEl) return;

  function loadHistory() {
    try {
      return JSON.parse(localStorage.getItem(HISTORY_STORAGE_KEY) || "[]");
    } catch (_) {
      return [];
    }
  }

  function buildMarkdown(r) {
    const lines = [
      `# Báo cáo luyện phỏng vấn LingoPrep`,
      `- Thời gian: ${r.createdAt}`,
      `- Ngành nghề: ${r.industry} | Cấp độ: ${r.level} | Ngôn ngữ: ${r.language}`,
      `- Điểm tổng: ${r.overallScore}/100`,
      `- STAR: S=${r.starScores?.situation ?? "-"}/10, T=${r.starScores?.task ?? "-"}/10, A=${r.starScores?.action ?? "-"}/10, R=${r.starScores?.result ?? "-"}/10`,
      `- Tốc độ: ${r.averageWpm} WPM | Từ đệm: ${r.totalFillerCount}`,
      `- Văn phong: ${r.languageStyleNote || ""}`,
      ``
    ];
    (r.questionReviews || []).forEach((q, idx) => {
      lines.push(
        `## Câu ${idx + 1} (${q.score}/100)`,
        `Câu hỏi: ${q.questionText}`,
        `Gốc: ${q.originalAnswer}`,
        `Gợi ý STAR: ${q.improvedAnswer}`,
        `Nhận xét: ${q.feedback}`,
        ``
      );
    });
    return lines.join("\n");
  }

  function downloadFile(filename, content) {
    const blob = new Blob([content], { type: "text/plain;charset=utf-8" });
    const url = URL.createObjectURL(blob);
    const a = document.createElement("a");
    a.href = url;
    a.download = filename;
    document.body.appendChild(a);
    a.click();
    a.remove();
    URL.revokeObjectURL(url);
  }

  function escapeHtml(str) {
    return String(str || "")
      .replace(/&/g, "&amp;")
      .replace(/</g, "&lt;")
      .replace(/>/g, "&gt;")
      .replace(/"/g, "&quot;");
  }

  function render() {
    const items = loadHistory();
    if (summaryEl) {
      if (items.length === 0) {
        summaryEl.textContent = "Chưa có phiên chấm điểm STAR nào được lưu.";
      } else {
        const avg = Math.round(items.reduce((s, x) => s + (x.overallScore || 0), 0) / items.length);
        const latest = items[0].overallScore || 0;
        summaryEl.textContent = `${items.length} phiên đã lưu · Điểm gần nhất: ${latest}/100 · Trung bình: ${avg}/100`;
      }
    }

    if (items.length === 0) {
      listEl.innerHTML = `
        <div class="iv-history-empty">
          Bạn chưa hoàn thành phiên phỏng vấn chấm điểm STAR nào. Hãy bấm <strong>Phòng phỏng vấn</strong> để bắt đầu luyện và lưu tiến bộ.
        </div>
      `;
      return;
    }

    listEl.innerHTML = items.map((r, idx) => `
      <article class="iv-history-item">
        <div class="iv-history-top">
          <strong>${escapeHtml(r.industry)} · ${escapeHtml(r.level)} · <span class="font-mono-tabular">${escapeHtml(r.language)}</span></strong>
          <span class="iv-progress-pill font-mono-tabular">${r.overallScore}/100</span>
        </div>
        <div class="small text-secondary font-mono-tabular">
          ${escapeHtml(r.createdAt)} · STAR ${r.starScores?.situation ?? "-"}/${r.starScores?.task ?? "-"}/${r.starScores?.action ?? "-"}/${r.starScores?.result ?? "-"} · ${r.averageWpm} WPM · ${r.totalFillerCount} từ đệm
        </div>
        <div class="small text-secondary">${escapeHtml(r.languageStyleNote || "")}</div>
        <div class="d-flex gap-2 mt-1">
          <button type="button" class="rm-btn-view" data-export-idx="${idx}">Tải .md</button>
          <button type="button" class="rm-btn-delete" data-del-idx="${idx}">Xóa</button>
        </div>
      </article>
    `).join("");

    listEl.querySelectorAll("[data-export-idx]").forEach(btn => {
      btn.addEventListener("click", () => {
        const idx = Number(btn.getAttribute("data-export-idx"));
        const item = loadHistory()[idx];
        if (item) {
          downloadFile(`lingoprep-session-${idx + 1}.md`, buildMarkdown(item));
        }
      });
    });

    listEl.querySelectorAll("[data-del-idx]").forEach(btn => {
      btn.addEventListener("click", () => {
        const idx = Number(btn.getAttribute("data-del-idx"));
        const arr = loadHistory();
        arr.splice(idx, 1);
        localStorage.setItem(HISTORY_STORAGE_KEY, JSON.stringify(arr));
        render();
      });
    });
  }

  render();
});
