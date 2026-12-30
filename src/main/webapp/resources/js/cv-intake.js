/* =========================================================
   LINGOPREP — CV INTAKE CONTROLLER (CAMERA OCR + FILE UPLOAD)
   - Popover menu ("+") with 2 choices: Camera & File Upload
   - Live webcam modal with strict track.stop() cleanup
   - On-demand Tesseract.js OCR (vie+eng) with progress bar
   - Backend extraction & qwen3:1.7b summarization integration
========================================================= */
(function (global) {
  "use strict";

  const MAX_FILE_BYTES = 10 * 1024 * 1024; // 10 MB
  const DOC_EXTENSIONS = new Set(["pdf", "docx", "txt", "md"]);
  const IMAGE_EXTENSIONS = new Set(["jpg", "jpeg", "png", "webp"]);
  const TESSERACT_CDN_URL = "https://cdn.jsdelivr.net/npm/tesseract.js@5/dist/tesseract.min.js";

  let tesseractLoadPromise = null;

  function loadTesseract() {
    if (global.Tesseract) {
      return Promise.resolve(global.Tesseract);
    }
    if (tesseractLoadPromise) {
      return tesseractLoadPromise;
    }

    tesseractLoadPromise = new Promise(function (resolve, reject) {
      const script = document.createElement("script");
      script.src = TESSERACT_CDN_URL;
      script.async = true;
      script.onload = function () {
        if (global.Tesseract) {
          resolve(global.Tesseract);
        } else {
          tesseractLoadPromise = null;
          reject(new Error("Không thể khởi tạo bộ đọc chữ OCR."));
        }
      };
      script.onerror = function () {
        tesseractLoadPromise = null;
        reject(new Error("Không thể tải thư viện OCR (cần kết nối mạng lần đầu). Bạn có thể tải file PDF/DOCX/TXT thay thế."));
      };
      document.head.appendChild(script);
    });

    return tesseractLoadPromise;
  }

  function getFileExtension(filename) {
    const clean = (filename || "").trim();
    const dotIdx = clean.lastIndexOf(".");
    if (dotIdx < 0 || dotIdx === clean.length - 1) return "";
    return clean.slice(dotIdx + 1).toLowerCase();
  }

  document.addEventListener("DOMContentLoaded", function () {
    const jdInput = document.getElementById("ivJdInput");
    const addBtn = document.getElementById("cvAddBtn");
    const menuEl = document.getElementById("cvActionMenu");
    const cameraOptBtn = document.getElementById("cvCameraOption");
    const uploadOptBtn = document.getElementById("cvUploadOption");
    const fileInput = document.getElementById("cvFileInput");
    const cameraFallbackInput = document.getElementById("cvCameraFallbackInput");

    if (!jdInput || !addBtn || !menuEl) {
      return;
    }

    // Status & Summary UI
    const statusStack = document.getElementById("cvStatusStack");
    const fileChip = document.getElementById("cvFileChip");
    const fileNameEl = document.getElementById("cvFileName");
    const replaceFileBtn = document.getElementById("cvReplaceFileBtn");
    const removeFileBtn = document.getElementById("cvRemoveFileBtn");
    const progressBox = document.getElementById("cvProgressBox");
    const progressLabel = document.getElementById("cvProgressLabel");
    const progressPercent = document.getElementById("cvProgressPercent");
    const progressFill = document.getElementById("cvProgressFill");
    const errorBanner = document.getElementById("cvErrorBanner");

    const summaryCard = document.getElementById("cvSummaryCard");
    const summaryTitle = document.getElementById("cvSummaryTitle");
    const summaryQuickEditBtn = document.getElementById("cvQuickEditBtn");
    const summaryClearBtn = document.getElementById("cvClearCvBtn");
    const skillSection = document.getElementById("cvSkillSection");
    const skillTagsEl = document.getElementById("cvSkillTags");
    const projectSection = document.getElementById("cvProjectSection");
    const projectListEl = document.getElementById("cvProjectList");

    // Camera Modal UI
    const modalBackdrop = document.getElementById("cvCameraModal");
    const modalCloseBtn = document.getElementById("cvCameraCloseBtn");
    const cameraStage = document.getElementById("cvCameraStage");
    const cameraVideo = document.getElementById("cvCameraVideo");
    const cameraPreview = document.getElementById("cvCameraPreview");
    const cameraCanvas = document.getElementById("cvCameraCanvas");
    const cameraFrameGuide = document.getElementById("cvFrameGuide");
    const cameraFallbackBox = document.getElementById("cvCameraFallback");
    const cameraFallbackMsg = document.getElementById("cvCameraFallbackMsg");
    const cameraFallbackPickBtn = document.getElementById("cvCameraFallbackPickBtn");
    const captureBtn = document.getElementById("cvCaptureBtn");
    const retakeBtn = document.getElementById("cvRetakeBtn");
    const usePhotoBtn = document.getElementById("cvUsePhotoBtn");

    // State
    let cvProfile = null;
    let cvDraftSessionId = null;
    let activeStream = null;
    let capturedBlob = null;
    let capturedPreviewUrl = null;
    let isBusy = false;

    function ensureDraftSessionId() {
      if (!cvDraftSessionId) {
        cvDraftSessionId = (global.crypto && typeof global.crypto.randomUUID === "function")
          ? "cvdraft-" + global.crypto.randomUUID()
          : "cvdraft-" + Date.now() + "-" + Math.random().toString(36).slice(2, 10);
      }
      return cvDraftSessionId;
    }

    function getSelectedIndustry() {
      const selected = document.querySelector("[data-industry].is-selected");
      return selected ? selected.getAttribute("data-industry") : "IT";
    }

    function notifyRagUpdated() {
      global.dispatchEvent(new CustomEvent("lp:rag-refresh"));
    }

    // Expose CV profile & draft sessionId cleanly for interview-studio.js
    global.LingoPrepCvIntake = {
      getCvProfile: function () {
        if (!cvProfile) return null;
        // Đồng bộ các dòng bullet nếu người dùng đã chỉnh sửa tay trong textarea
        const editedLines = jdInput.value
          .split(/\r?\n/)
          .map(line => line.replace(/^\s*[-*•]\s*/, "").trim())
          .filter(line => line.length >= 4)
          .slice(0, 7);

        return {
          summary_bullets: editedLines.length > 0 ? editedLines : (cvProfile.summary_bullets || []),
          core_skills: cvProfile.core_skills || [],
          projects: cvProfile.projects || []
        };
      },
      getCvSessionId: function () {
        return cvDraftSessionId;
      },
      clearCvProfile: function () {
        clearCvState(true);
      }
    };

    // =========================================================
    // POPOVER MENU ("+")
    // =========================================================
    function openMenu() {
      menuEl.classList.remove("iv-hidden");
      addBtn.setAttribute("aria-expanded", "true");
    }

    function closeMenu(returnFocus) {
      if (menuEl.classList.contains("iv-hidden")) return;
      menuEl.classList.add("iv-hidden");
      addBtn.setAttribute("aria-expanded", "false");
      if (returnFocus) {
        addBtn.focus();
      }
    }

    addBtn.addEventListener("click", function (event) {
      event.stopPropagation();
      if (isBusy) return;
      if (menuEl.classList.contains("iv-hidden")) {
        openMenu();
      } else {
        closeMenu(false);
      }
    });

    document.addEventListener("click", function (event) {
      if (!menuEl.classList.contains("iv-hidden")) {
        if (!menuEl.contains(event.target) && !addBtn.contains(event.target)) {
          closeMenu(false);
        }
      }
    });

    document.addEventListener("keydown", function (event) {
      if (event.key !== "Escape") return;
      if (modalBackdrop && !modalBackdrop.classList.contains("iv-hidden")) {
        closeCameraModal();
        return;
      }
      if (!menuEl.classList.contains("iv-hidden")) {
        closeMenu(true);
      }
    });

    // =========================================================
    // STATUS, PROGRESS & SUMMARY RENDERING
    // =========================================================
    function syncStatusStackVisibility() {
      const anyVisible =
        !fileChip.classList.contains("iv-hidden") ||
        !progressBox.classList.contains("iv-hidden") ||
        !errorBanner.classList.contains("iv-hidden");
      statusStack.classList.toggle("iv-hidden", !anyVisible);
    }

    function showError(message) {
      errorBanner.textContent = message;
      errorBanner.classList.remove("iv-hidden");
      syncStatusStackVisibility();
    }

    function clearError() {
      errorBanner.textContent = "";
      errorBanner.classList.add("iv-hidden");
      syncStatusStackVisibility();
    }

    function showFileChip(name) {
      fileNameEl.textContent = name || "CV đã chọn";
      fileChip.classList.remove("iv-hidden");
      syncStatusStackVisibility();
    }

    function hideFileChip() {
      fileNameEl.textContent = "";
      fileChip.classList.add("iv-hidden");
      syncStatusStackVisibility();
    }

    function showProgress(label, percent) {
      progressLabel.textContent = label;
      if (typeof percent === "number") {
        const clamped = Math.max(0, Math.min(100, Math.round(percent)));
        progressPercent.textContent = clamped + "%";
        progressFill.classList.remove("is-indeterminate");
        progressFill.style.width = clamped + "%";
      } else {
        progressPercent.textContent = "";
        progressFill.style.width = "";
        progressFill.classList.add("is-indeterminate");
      }
      progressBox.classList.remove("iv-hidden");
      syncStatusStackVisibility();
    }

    function hideProgress() {
      progressBox.classList.add("iv-hidden");
      progressFill.classList.remove("is-indeterminate");
      progressFill.style.width = "0%";
      syncStatusStackVisibility();
    }

    function setBusy(busy) {
      isBusy = busy;
      addBtn.disabled = busy;
      if (replaceFileBtn) replaceFileBtn.disabled = busy;
      if (removeFileBtn) removeFileBtn.disabled = busy;
    }

    function renderSummary(data) {
      const bullets = Array.isArray(data.summary_bullets) ? data.summary_bullets : [];
      const skills = Array.isArray(data.core_skills) ? data.core_skills : [];
      const projects = Array.isArray(data.projects) ? data.projects : [];

      cvProfile = {
        summary_bullets: bullets,
        core_skills: skills,
        projects: projects
      };

      // Điền 5-7 gạch đầu dòng vào ô textarea (người dùng vẫn sửa tay được)
      jdInput.value = bullets.map(b => "- " + b).join("\n");
      jdInput.dispatchEvent(new Event("input", { bubbles: true }));

      summaryTitle.textContent =
        "Robot đã rút trích " + bullets.length + " ý chính từ CV" +
        (data.summarized_by_ai === false ? " (rút trích nhanh)" : "");

      skillTagsEl.innerHTML = "";
      if (skills.length > 0) {
        skills.forEach(function (skill) {
          const tag = document.createElement("span");
          tag.className = "cv-skill-tag";
          tag.textContent = skill;
          skillTagsEl.appendChild(tag);
        });
        skillSection.classList.remove("iv-hidden");
      } else {
        skillSection.classList.add("iv-hidden");
      }

      projectListEl.innerHTML = "";
      if (projects.length > 0) {
        projects.forEach(function (proj) {
          const li = document.createElement("li");
          li.className = "cv-project-item";

          const nameEl = document.createElement("strong");
          nameEl.textContent = proj.name || "Dự án trong CV";
          li.appendChild(nameEl);

          const tech = proj.tech_stack || proj.techStack || "";
          if (tech) {
            const techEl = document.createElement("span");
            techEl.className = "cv-project-tech iv-mono";
            techEl.textContent = "· " + tech;
            li.appendChild(techEl);
          }
          projectListEl.appendChild(li);
        });
        projectSection.classList.remove("iv-hidden");
      } else {
        projectSection.classList.add("iv-hidden");
      }

      summaryCard.classList.remove("iv-hidden");
      notifyRagUpdated();
    }

    function clearCvState(clearTextarea) {
      const oldSessionId = cvDraftSessionId;
      cvDraftSessionId = null;
      cvProfile = null;
      hideFileChip();
      hideProgress();
      clearError();
      summaryCard.classList.add("iv-hidden");
      skillTagsEl.innerHTML = "";
      projectListEl.innerHTML = "";
      if (fileInput) fileInput.value = "";
      if (cameraFallbackInput) cameraFallbackInput.value = "";
      if (clearTextarea) {
        jdInput.value = "";
      }
      if (oldSessionId) {
        fetch("/api/cv/session/" + encodeURIComponent(oldSessionId), { method: "DELETE" })
          .finally(notifyRagUpdated);
      } else {
        notifyRagUpdated();
      }
    }

    if (summaryQuickEditBtn) {
      summaryQuickEditBtn.addEventListener("click", function () {
        jdInput.focus();
        jdInput.setSelectionRange(jdInput.value.length, jdInput.value.length);
      });
    }

    if (summaryClearBtn) {
      summaryClearBtn.addEventListener("click", function () {
        clearCvState(true);
      });
    }

    if (removeFileBtn) {
      removeFileBtn.addEventListener("click", function () {
        if (!isBusy) clearCvState(true);
      });
    }

    if (replaceFileBtn) {
      replaceFileBtn.addEventListener("click", function () {
        if (!isBusy && fileInput) {
          fileInput.value = "";
          fileInput.click();
        }
      });
    }

    // =========================================================
    // OCR & BACKEND SUMMARIZATION PIPELINES
    // =========================================================
    async function extractJsonError(response, fallbackMsg) {
      try {
        const data = await response.json();
        if (data && data.message) return data.message;
      } catch (_) {
        // Bỏ qua nếu response không phải JSON
      }
      return fallbackMsg;
    }

    async function summarizeRawTextOnBackend(rawText, sourceName) {
      showProgress("Robot đang tóm tắt CV thành 5–7 ý chính...", null);

      const response = await fetch("/api/cv/summarize-text", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          rawText: rawText,
          sourceName: sourceName,
          sessionId: ensureDraftSessionId(),
          industry: getSelectedIndustry()
        })
      });

      if (!response.ok) {
        const msg = await extractJsonError(response, "Không thể tóm tắt nội dung CV (HTTP " + response.status + ").");
        throw new Error(msg);
      }

      return response.json();
    }

    async function processDocumentFile(file) {
      clearError();
      setBusy(true);
      showFileChip(file.name);
      showProgress("Đang trích xuất và tóm tắt CV...", null);

      try {
        const formData = new FormData();
        formData.append("file", file);
        formData.append("sessionId", ensureDraftSessionId());
        formData.append("industry", getSelectedIndustry());

        const response = await fetch("/api/cv/extract-and-summarize", {
          method: "POST",
          body: formData
        });

        if (!response.ok) {
          const msg = await extractJsonError(response, "Không thể đọc tệp CV (HTTP " + response.status + ").");
          throw new Error(msg);
        }

        const data = await response.json();
        renderSummary(data);
      } catch (err) {
        showError(err.message || "Không thể xử lý tệp CV. Vui lòng thử lại.");
      } finally {
        hideProgress();
        setBusy(false);
      }
    }

    async function processImageWithOcr(imageSource, displayName) {
      clearError();
      setBusy(true);
      showFileChip(displayName);
      showProgress("Đang khởi tạo bộ đọc chữ OCR...", 5);

      try {
        const Tesseract = await loadTesseract();
        const result = await Tesseract.recognize(imageSource, "vie+eng", {
          logger: function (info) {
            if (!info) return;
            const pct = typeof info.progress === "number" ? Math.round(info.progress * 100) : null;
            if (info.status === "recognizing text" && pct !== null) {
              showProgress("Đang đọc chữ từ ảnh CV... " + pct + "%", pct);
            } else if (info.status === "loading language traineddata") {
              showProgress("Đang tải dữ liệu ngôn ngữ OCR (vie+eng)...", pct !== null ? Math.max(10, Math.round(pct * 0.4)) : null);
            }
          }
        });

        const extractedText = (result && result.data && result.data.text ? result.data.text : "").trim();
        if (extractedText.length < 15) {
          throw new Error("Ảnh quá mờ hoặc không nhận diện đủ chữ trên CV. Hãy chụp rõ hơn ở nơi đủ sáng hoặc tải tệp PDF/DOCX.");
        }

        const summary = await summarizeRawTextOnBackend(extractedText, displayName);
        renderSummary(summary);
      } catch (err) {
        showError(err.message || "Không thể đọc chữ từ ảnh CV. Vui lòng thử ảnh rõ hơn.");
      } finally {
        hideProgress();
        setBusy(false);
      }
    }

    function handleSelectedFile(file) {
      if (!file) return;
      clearError();

      if (file.size > MAX_FILE_BYTES) {
        showError("Tệp \"" + file.name + "\" lớn hơn 10 MB. Vui lòng chọn tệp nhẹ hơn.");
        return;
      }

      const ext = getFileExtension(file.name);
      if (DOC_EXTENSIONS.has(ext)) {
        processDocumentFile(file);
        return;
      }
      if (IMAGE_EXTENSIONS.has(ext) || (file.type && file.type.startsWith("image/"))) {
        processImageWithOcr(file, file.name);
        return;
      }

      showError("Định dạng tệp chưa hỗ trợ. Hãy chọn PDF, DOCX, TXT, MD hoặc ảnh JPG/PNG.");
    }

    uploadOptBtn.addEventListener("click", function () {
      closeMenu(false);
      if (isBusy || !fileInput) return;
      fileInput.value = "";
      fileInput.click();
    });

    fileInput.addEventListener("change", function () {
      const file = fileInput.files && fileInput.files[0];
      if (file) {
        handleSelectedFile(file);
      }
    });

    if (cameraFallbackInput) {
      cameraFallbackInput.addEventListener("change", function () {
        const file = cameraFallbackInput.files && cameraFallbackInput.files[0];
        if (file) {
          closeCameraModal();
          handleSelectedFile(file);
        }
      });
    }

    // =========================================================
    // CAMERA MODAL (LIVE PREVIEW, CAPTURE, STRICT CLEANUP)
    // =========================================================
    function stopCameraStream() {
      if (activeStream) {
        activeStream.getTracks().forEach(function (track) {
          try {
            track.stop();
          } catch (_) {
            // Bỏ qua nếu track đã dừng
          }
        });
        activeStream = null;
      }
      if (cameraVideo) {
        cameraVideo.srcObject = null;
      }
    }

    function clearCapturedPhoto() {
      capturedBlob = null;
      if (capturedPreviewUrl) {
        URL.revokeObjectURL(capturedPreviewUrl);
        capturedPreviewUrl = null;
      }
      if (cameraPreview) {
        cameraPreview.removeAttribute("src");
        cameraPreview.classList.add("iv-hidden");
      }
    }

    function setCameraModalMode(mode) {
      // mode: "live" | "captured" | "fallback"
      cameraStage.classList.toggle("iv-hidden", mode === "fallback");
      cameraFallbackBox.classList.toggle("iv-hidden", mode !== "fallback");

      cameraVideo.classList.toggle("iv-hidden", mode !== "live");
      cameraFrameGuide.classList.toggle("iv-hidden", mode !== "live");
      cameraPreview.classList.toggle("iv-hidden", mode !== "captured");

      captureBtn.classList.toggle("iv-hidden", mode !== "live");
      retakeBtn.classList.toggle("iv-hidden", mode !== "captured");
      usePhotoBtn.classList.toggle("iv-hidden", mode !== "captured");
    }

    function showCameraFallback(reasonText) {
      stopCameraStream();
      clearCapturedPhoto();
      cameraFallbackMsg.textContent = reasonText;
      setCameraModalMode("fallback");
    }

    async function startCameraStream() {
      stopCameraStream();
      clearCapturedPhoto();

      if (!navigator.mediaDevices || typeof navigator.mediaDevices.getUserMedia !== "function") {
        showCameraFallback(
          "Trình duyệt không hỗ trợ mở camera trực tiếp (cần HTTPS hoặc localhost). Bạn có thể chọn ảnh CV có sẵn từ máy."
        );
        return;
      }

      try {
        let stream;
        try {
          stream = await navigator.mediaDevices.getUserMedia({
            video: { facingMode: { ideal: "environment" } },
            audio: false
          });
        } catch (constraintErr) {
          if (constraintErr && (constraintErr.name === "OverconstrainedError" || constraintErr.name === "NotFoundError")) {
            stream = await navigator.mediaDevices.getUserMedia({ video: true, audio: false });
          } else {
            throw constraintErr;
          }
        }

        // Phòng trường hợp người dùng đã đóng modal trong lúc chờ cấp quyền
        if (modalBackdrop.classList.contains("iv-hidden")) {
          stream.getTracks().forEach(t => t.stop());
          return;
        }

        activeStream = stream;
        cameraVideo.srcObject = stream;
        await cameraVideo.play();
        setCameraModalMode("live");
      } catch (err) {
        if (err && (err.name === "NotAllowedError" || err.name === "PermissionDeniedError")) {
          showCameraFallback(
            "Bạn đã từ chối quyền dùng camera. Hãy cấp quyền camera trong trình duyệt hoặc chọn ảnh CV trực tiếp từ máy."
          );
        } else if (err && (err.name === "NotFoundError" || err.name === "DevicesNotFoundError")) {
          showCameraFallback(
            "Không tìm thấy webcam trên thiết bị này. Bạn có thể chọn ảnh CV có sẵn từ máy để trích xuất chữ."
          );
        } else {
          showCameraFallback(
            "Không thể mở camera lúc này. Bạn có thể chọn ảnh CV trực tiếp từ máy để phân tích."
          );
        }
      }
    }

    function openCameraModal() {
      modalBackdrop.classList.remove("iv-hidden");
      document.body.style.overflow = "hidden";
      startCameraStream();
    }

    function closeCameraModal() {
      stopCameraStream();
      clearCapturedPhoto();
      modalBackdrop.classList.add("iv-hidden");
      document.body.style.overflow = "";
    }

    cameraOptBtn.addEventListener("click", function () {
      closeMenu(false);
      if (isBusy) return;
      openCameraModal();
    });

    modalCloseBtn.addEventListener("click", closeCameraModal);

    modalBackdrop.addEventListener("click", function (event) {
      if (event.target === modalBackdrop) {
        closeCameraModal();
      }
    });

    if (cameraFallbackPickBtn && cameraFallbackInput) {
      cameraFallbackPickBtn.addEventListener("click", function () {
        cameraFallbackInput.value = "";
        cameraFallbackInput.click();
      });
    }

    captureBtn.addEventListener("click", function () {
      if (!cameraVideo || !cameraVideo.videoWidth || !cameraVideo.videoHeight) {
        return;
      }

      cameraCanvas.width = cameraVideo.videoWidth;
      cameraCanvas.height = cameraVideo.videoHeight;
      const ctx = cameraCanvas.getContext("2d");
      ctx.drawImage(cameraVideo, 0, 0, cameraCanvas.width, cameraCanvas.height);

      cameraCanvas.toBlob(function (blob) {
        if (!blob) return;
        clearCapturedPhoto();
        capturedBlob = blob;
        capturedPreviewUrl = URL.createObjectURL(blob);
        cameraPreview.src = capturedPreviewUrl;
        setCameraModalMode("captured");
      }, "image/jpeg", 0.92);
    });

    retakeBtn.addEventListener("click", function () {
      clearCapturedPhoto();
      if (activeStream && activeStream.active) {
        setCameraModalMode("live");
      } else {
        startCameraStream();
      }
    });

    usePhotoBtn.addEventListener("click", function () {
      if (!capturedBlob) return;
      const photoToProcess = capturedBlob;
      // Tắt camera và đóng modal ngay trước khi chạy OCR
      closeCameraModal();
      processImageWithOcr(photoToProcess, "anh-chup-cv.jpg");
    });

    global.addEventListener("pagehide", stopCameraStream);
  });
})(window);
