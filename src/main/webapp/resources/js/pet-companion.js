/* =========================================================
   LINGOPREP — INTERACTIVE PET COMPANION
   Features:
   - 4 vector SVG characters persisted via localStorage
   - Smooth eye tracking (Math.atan2, clamped inside sockets)
   - Constant-speed click-to-move via requestAnimationFrame
   - 7-second idle auto-return to home anchor
   - Head-attached speech bubble with viewport edge clamping
     and non-repeating quote rotation across homepage loads
========================================================= */
(function () {
  'use strict';

  var STORAGE_PET_KEY = 'lingoprep_pet_character';
  var STORAGE_QUOTE_LAST_KEY = 'lingoprep_pet_quote_last';
  var STORAGE_QUOTE_QUEUE_KEY = 'lingoprep_pet_quote_queue';

  var AUTO_RETURN_DELAY_MS = 7000;
  var DESKTOP_SPEED_PX_PER_SEC = 285;
  var MOBILE_SPEED_PX_PER_SEC = 225;
  var PUPIL_MAX_RADIUS = 2.55;
  var BUBBLE_GAP_PX = 10;

  var INTERACTIVE_IGNORE_SELECTOR = [
    'a',
    'button',
    'input',
    'select',
    'textarea',
    'label',
    'option',
    'summary',
    '[role="button"]',
    '[role="link"]',
    '[contenteditable="true"]',
    'header',
    '.lp-header',
    'footer',
    '.lp-footer',
    'nav',
    '.lp-pet-dock',
    '.lp-pet-bubble',
    '.lp-pet-actor'
  ].join(', ');

  var PET_CATALOG = {
    cat: {
      name: 'Mèo Mướp',
      greeting: 'Meo! Mèo Mướp trực ca cùng bạn — vào làm thử một câu hỏi nhé.',
      eyes: [
        { cx: 36, cy: 40 },
        { cx: 52, cy: 40 }
      ]
    },
    dog: {
      name: 'Cún Corgi',
      greeting: 'Gâu! Corgi sẵn sàng rồi, bấm chỗ nào mình chạy tới chỗ đó ngay.',
      eyes: [
        { cx: 36, cy: 41 },
        { cx: 52, cy: 41 }
      ]
    },
    robot: {
      name: 'Robot Mini Lingo',
      greeting: 'Robot Mini Lingo đã kết nối. Sẵn sàng luyện phỏng vấn 4 ngôn ngữ chưa?',
      eyes: [
        { cx: 36, cy: 40 },
        { cx: 52, cy: 40 }
      ]
    },
    fox: {
      name: 'Cáo Nhỏ',
      greeting: 'Chào bạn! Cáo Nhỏ chuyên gom ý sắc gọn cho câu trả lời STAR đây.',
      eyes: [
        { cx: 36, cy: 42 },
        { cx: 52, cy: 42 }
      ]
    }
  };

  var HOME_QUOTES = [
    'Sẵn sàng thử 1 câu hỏi chưa? Trả lời gọn theo mạch STAR là ăn điểm ngay.',
    'Hôm nay luyện Tiếng Việt, English, 日本語 hay 한국어? Bấm nút xanh là vào phòng.',
    'Mẹo nhỏ: thêm một con số kết quả cụ thể sẽ thuyết phục hơn cả đoạn dài dòng.',
    'Nói tiếng Anh hơi vấp cũng không sao — tập trước ở đây để vào buổi thật đỡ khớp.',
    'Đang ngồi chỗ ồn ào? Trong phòng phỏng vấn vẫn có thể gõ câu trả lời thay vì nói.',
    'Luyện tiếng Nhật hay tiếng Hàn, nhớ giữ nhịp nói vừa phải và ngắt câu rõ ràng.',
    'Một câu trả lời phỏng vấn nên gói trong dưới 2 phút rưỡi, đủ bối cảnh và kết quả.',
    'Bấm vào khoảng trống trên trang xem mình chạy tới đó nhanh cỡ nào nhé.',
    'Nếu bị hỏi xoáy thêm một nhịp, cứ bám đúng phần việc bạn trực tiếp làm.',
    'Khởi động bằng câu "Giới thiệu bản thân" trong 60 giây trước khi vào câu khó hơn.',
    'Lỡ quên ý giữa chừng? Phòng luyện có sẵn gợi ý ý chính và bản dịch tiếng Việt.',
    'Hôm qua luyện rồi thì hôm nay thử đổi người phỏng vấn sang kiểu "Khó tính" xem sao.',
    'Trả lời lại cùng một câu hỏi 2 lần, bạn sẽ thấy mình bỏ bớt từ đệm rõ rệt.',
    'Muốn đổi bạn đồng hành? Chọn mèo, cún, cáo hoặc robot ở ô góc dưới này nhé.'
  ];

  function buildPetSvg(type) {
    if (type === 'dog') {
      return (
        '<svg class="lp-pet-svg" viewBox="0 0 88 88" fill="none" aria-hidden="true">' +
          '<g class="lp-pet-body-group">' +
            '<path class="lp-pet-tail" d="M23 59 C17 55 17 48 22 48 C25 48 26 53 26 58 Z" fill="#D99B52" stroke="#15171A" stroke-width="1.75" stroke-linejoin="round"/>' +
            '<rect class="lp-pet-leg-back" x="31" y="64" width="9" height="12" rx="4.5" fill="#FFFDF9" stroke="#15171A" stroke-width="1.75"/>' +
            '<rect class="lp-pet-leg-front" x="48" y="64" width="9" height="12" rx="4.5" fill="#FFFDF9" stroke="#15171A" stroke-width="1.75"/>' +
            '<path d="M26 53 C26 44 33 41 44 41 C55 41 62 44 62 53 L61 65 C61 69 57 71 52 71 L36 71 C31 71 27 69 27 65 Z" fill="#E3A85E" stroke="#15171A" stroke-width="1.75" stroke-linejoin="round"/>' +
            '<path d="M35 51 C35 48 39 47 44 47 C49 47 53 48 53 51 L52 67 C52 69 49 70 44 70 C39 70 36 69 36 67 Z" fill="#FFFDF9"/>' +
            '<path d="M32 51 Q44 55 56 51" stroke="#0F766E" stroke-width="3.2" stroke-linecap="round"/>' +
            '<circle cx="44" cy="55" r="2.6" fill="#0F766E" stroke="#15171A" stroke-width="1.2"/>' +
            '<g class="lp-pet-head">' +
              '<path class="lp-pet-ear-left" d="M26 32 L18 14 C17 11 21 9 24 11 L36 22 Z" fill="#D99B52" stroke="#15171A" stroke-width="1.75" stroke-linejoin="round"/>' +
              '<path class="lp-pet-ear-left" d="M26 27 L21 15 L31 23 Z" fill="#F2CFC2"/>' +
              '<path class="lp-pet-ear-right" d="M62 32 L70 14 C71 11 67 9 64 11 L52 22 Z" fill="#D99B52" stroke="#15171A" stroke-width="1.75" stroke-linejoin="round"/>' +
              '<path class="lp-pet-ear-right" d="M62 27 L67 15 L57 23 Z" fill="#F2CFC2"/>' +
              '<rect x="23" y="22" width="42" height="31" rx="15.5" fill="#E3A85E" stroke="#15171A" stroke-width="1.75"/>' +
              '<path d="M41 23 L47 23 L46 36 C51 37 56 41 56 46 C56 50 51 52 44 52 C37 52 32 50 32 46 C32 41 37 37 42 36 Z" fill="#FFFDF9"/>' +
              '<circle cx="36" cy="41" r="4.6" fill="#FFFFFF" stroke="#15171A" stroke-width="1.5"/>' +
              '<circle cx="52" cy="41" r="4.6" fill="#FFFFFF" stroke="#15171A" stroke-width="1.5"/>' +
              '<circle class="lp-pet-pupil" data-eye="0" cx="36" cy="41" r="2.2" fill="#15171A"/>' +
              '<circle class="lp-pet-pupil" data-eye="1" cx="52" cy="41" r="2.2" fill="#15171A"/>' +
              '<circle class="lp-pet-pupil-glint" data-eye="0" cx="35.1" cy="40.1" r="0.7" fill="#FFFFFF"/>' +
              '<circle class="lp-pet-pupil-glint" data-eye="1" cx="51.1" cy="40.1" r="0.7" fill="#FFFFFF"/>' +
              '<path class="lp-pet-eyelid" d="M31 41 Q36 37 41 41 Q36 45 31 41 Z" fill="#E3A85E" stroke="#15171A" stroke-width="1.4"/>' +
              '<path class="lp-pet-eyelid" d="M47 41 Q52 37 57 41 Q52 45 47 41 Z" fill="#E3A85E" stroke="#15171A" stroke-width="1.4"/>' +
              '<ellipse cx="44" cy="45.2" rx="2.8" ry="2" fill="#15171A"/>' +
              '<path d="M40.5 48.2 Q44 51 47.5 48.2" stroke="#15171A" stroke-width="1.5" stroke-linecap="round"/>' +
            '</g>' +
          '</g>' +
        '</svg>'
      );
    }

    if (type === 'robot') {
      return (
        '<svg class="lp-pet-svg" viewBox="0 0 88 88" fill="none" aria-hidden="true">' +
          '<g class="lp-pet-body-group">' +
            '<rect class="lp-pet-leg-back" x="32" y="65" width="8.5" height="11" rx="4" fill="#E8ECEB" stroke="#15171A" stroke-width="1.75"/>' +
            '<rect class="lp-pet-leg-front" x="47.5" y="65" width="8.5" height="11" rx="4" fill="#E8ECEB" stroke="#15171A" stroke-width="1.75"/>' +
            '<rect x="27" y="48" width="34" height="21" rx="9" fill="#FFFFFF" stroke="#15171A" stroke-width="1.75"/>' +
            '<rect x="35" y="54" width="18" height="8" rx="4" fill="#EDF7F5" stroke="#BFE3DD" stroke-width="1.2"/>' +
            '<rect x="39" y="57" width="2" height="2.6" rx="1" fill="#0F766E"/>' +
            '<rect x="43" y="55.8" width="2" height="4.8" rx="1" fill="#0F766E"/>' +
            '<rect x="47" y="56.6" width="2" height="3.2" rx="1" fill="#0F766E"/>' +
            '<g class="lp-pet-head">' +
              '<line x1="44" y1="12" x2="44" y2="21" stroke="#15171A" stroke-width="1.75" stroke-linecap="round"/>' +
              '<circle cx="44" cy="10.5" r="3" fill="#0F766E" stroke="#15171A" stroke-width="1.4"/>' +
              '<rect class="lp-pet-ear-left" x="18" y="34" width="5" height="11" rx="2.5" fill="#EDF7F5" stroke="#15171A" stroke-width="1.6"/>' +
              '<rect class="lp-pet-ear-right" x="65" y="34" width="5" height="11" rx="2.5" fill="#EDF7F5" stroke="#15171A" stroke-width="1.6"/>' +
              '<rect x="22" y="21" width="44" height="32" rx="12" fill="#FFFFFF" stroke="#15171A" stroke-width="1.75"/>' +
              '<rect x="27.5" y="27.5" width="33" height="19.5" rx="7" fill="#EDF7F5" stroke="#BFE3DD" stroke-width="1.3"/>' +
              '<circle cx="36" cy="40" r="4.8" fill="#FFFFFF" stroke="#15171A" stroke-width="1.45"/>' +
              '<circle cx="52" cy="40" r="4.8" fill="#FFFFFF" stroke="#15171A" stroke-width="1.45"/>' +
              '<circle class="lp-pet-pupil" data-eye="0" cx="36" cy="40" r="2.3" fill="#0F766E"/>' +
              '<circle class="lp-pet-pupil" data-eye="1" cx="52" cy="40" r="2.3" fill="#0F766E"/>' +
              '<circle class="lp-pet-pupil-glint" data-eye="0" cx="35.1" cy="39.1" r="0.7" fill="#FFFFFF"/>' +
              '<circle class="lp-pet-pupil-glint" data-eye="1" cx="51.1" cy="39.1" r="0.7" fill="#FFFFFF"/>' +
              '<path class="lp-pet-eyelid" d="M31 40 H41" stroke="#0F766E" stroke-width="2.2" stroke-linecap="round"/>' +
              '<path class="lp-pet-eyelid" d="M47 40 H57" stroke="#0F766E" stroke-width="2.2" stroke-linecap="round"/>' +
              '<path d="M40 49.5 Q44 51.5 48 49.5" stroke="#15171A" stroke-width="1.45" stroke-linecap="round"/>' +
            '</g>' +
          '</g>' +
        '</svg>'
      );
    }

    if (type === 'fox') {
      return (
        '<svg class="lp-pet-svg" viewBox="0 0 88 88" fill="none" aria-hidden="true">' +
          '<g class="lp-pet-body-group">' +
            '<path class="lp-pet-tail" d="M27 63 C14 63 11 50 18 44 C21 41 25 44 26 50 C27 54 29 58 29 62 Z" fill="#D4662A" stroke="#15171A" stroke-width="1.75" stroke-linejoin="round"/>' +
            '<path class="lp-pet-tail" d="M18 44 C20 42 23 44 23.5 48 L15.5 50 C15 47.5 16 45.5 18 44 Z" fill="#FFFDF9"/>' +
            '<rect class="lp-pet-leg-back" x="32" y="64" width="8.5" height="12" rx="4.2" fill="#2A2D32" stroke="#15171A" stroke-width="1.75"/>' +
            '<rect class="lp-pet-leg-front" x="48" y="64" width="8.5" height="12" rx="4.2" fill="#2A2D32" stroke="#15171A" stroke-width="1.75"/>' +
            '<path d="M27 54 C27 45 34 42 44 42 C54 42 61 45 61 54 L60 66 C60 69 56 71 51 71 L37 71 C32 71 28 69 28 66 Z" fill="#D4662A" stroke="#15171A" stroke-width="1.75" stroke-linejoin="round"/>' +
            '<path d="M36 53 C36 49 40 48 44 48 C48 48 52 49 52 53 L51 68 C51 69.5 48 70 44 70 C40 70 37 69.5 37 68 Z" fill="#FFFDF9"/>' +
            '<path d="M32 51.5 Q44 56 56 51.5" stroke="#0F766E" stroke-width="3.2" stroke-linecap="round"/>' +
            '<path d="M48 53.5 L51 60.5 L54.5 58.5 L52 52.5 Z" fill="#0F766E" stroke="#15171A" stroke-width="1.2" stroke-linejoin="round"/>' +
            '<g class="lp-pet-head">' +
              '<path class="lp-pet-ear-left" d="M26 32 L20 12 L37 23 Z" fill="#D4662A" stroke="#15171A" stroke-width="1.75" stroke-linejoin="round"/>' +
              '<path class="lp-pet-ear-left" d="M20 12 L27 16.5 L22.5 21 Z" fill="#2A2D32"/>' +
              '<path class="lp-pet-ear-right" d="M62 32 L68 12 L51 23 Z" fill="#D4662A" stroke="#15171A" stroke-width="1.75" stroke-linejoin="round"/>' +
              '<path class="lp-pet-ear-right" d="M68 12 L61 16.5 L65.5 21 Z" fill="#2A2D32"/>' +
              '<path d="M22 38 C22 28 31 22 44 22 C57 22 66 28 66 38 C66 47 56 53 44 53 C32 53 22 47 22 38 Z" fill="#D4662A" stroke="#15171A" stroke-width="1.75"/>' +
              '<path d="M23 41 C28 39 34 42 44 49 C54 42 60 39 65 41 C63 48 54 53 44 53 C34 53 25 48 23 41 Z" fill="#FFFDF9"/>' +
              '<circle cx="36" cy="42" r="4.5" fill="#FFFFFF" stroke="#15171A" stroke-width="1.5"/>' +
              '<circle cx="52" cy="42" r="4.5" fill="#FFFFFF" stroke="#15171A" stroke-width="1.5"/>' +
              '<circle class="lp-pet-pupil" data-eye="0" cx="36" cy="42" r="2.15" fill="#15171A"/>' +
              '<circle class="lp-pet-pupil" data-eye="1" cx="52" cy="42" r="2.15" fill="#15171A"/>' +
              '<circle class="lp-pet-pupil-glint" data-eye="0" cx="35.1" cy="41.1" r="0.7" fill="#FFFFFF"/>' +
              '<circle class="lp-pet-pupil-glint" data-eye="1" cx="51.1" cy="41.1" r="0.7" fill="#FFFFFF"/>' +
              '<path class="lp-pet-eyelid" d="M31.5 42 Q36 38.5 40.5 42 Q36 45.5 31.5 42 Z" fill="#D4662A" stroke="#15171A" stroke-width="1.35"/>' +
              '<path class="lp-pet-eyelid" d="M47.5 42 Q52 38.5 56.5 42 Q52 45.5 47.5 42 Z" fill="#D4662A" stroke="#15171A" stroke-width="1.35"/>' +
              '<polygon points="44,49.5 41.3,46.2 46.7,46.2" fill="#15171A"/>' +
            '</g>' +
          '</g>' +
        '</svg>'
      );
    }

    // Default: cat (Mèo Mướp)
    return (
      '<svg class="lp-pet-svg" viewBox="0 0 88 88" fill="none" aria-hidden="true">' +
        '<g class="lp-pet-body-group">' +
          '<path class="lp-pet-tail" d="M27 62 C18 62 15 53 19 46 C21 43 24 44 23.5 47 C22.5 51 24 55 29 56" stroke="#15171A" stroke-width="4.4" stroke-linecap="round"/>' +
          '<path class="lp-pet-tail" d="M27 62 C18 62 15 53 19 46 C21 43 24 44 23.5 47 C22.5 51 24 55 29 56" stroke="#D8CFC2" stroke-width="2" stroke-linecap="round"/>' +
          '<rect class="lp-pet-leg-back" x="32" y="64" width="8.5" height="12" rx="4.2" fill="#F2EDE4" stroke="#15171A" stroke-width="1.75"/>' +
          '<rect class="lp-pet-leg-front" x="48" y="64" width="8.5" height="12" rx="4.2" fill="#F2EDE4" stroke="#15171A" stroke-width="1.75"/>' +
          '<path d="M27 53 C27 44 34 41 44 41 C54 41 61 44 61 53 L60 66 C60 69 56 71 51 71 L37 71 C32 71 28 69 28 66 Z" fill="#E6DEC8" stroke="#15171A" stroke-width="1.75" stroke-linejoin="round"/>' +
          '<ellipse cx="44" cy="61" rx="9" ry="7.5" fill="#FAF8F3"/>' +
          '<path d="M32 50.5 Q44 54.5 56 50.5" stroke="#0F766E" stroke-width="3.2" stroke-linecap="round"/>' +
          '<circle cx="44" cy="54.2" r="2.4" fill="#0F766E" stroke="#15171A" stroke-width="1.2"/>' +
          '<g class="lp-pet-head">' +
            '<path class="lp-pet-ear-left" d="M27 31 L22 15 L37 24 Z" fill="#E6DEC8" stroke="#15171A" stroke-width="1.75" stroke-linejoin="round"/>' +
            '<path class="lp-pet-ear-left" d="M27.5 27.5 L24.5 18.5 L32.5 24 Z" fill="#E8C5BA"/>' +
            '<path class="lp-pet-ear-right" d="M61 31 L66 15 L51 24 Z" fill="#E6DEC8" stroke="#15171A" stroke-width="1.75" stroke-linejoin="round"/>' +
            '<path class="lp-pet-ear-right" d="M60.5 27.5 L63.5 18.5 L55.5 24 Z" fill="#E8C5BA"/>' +
            '<rect x="23" y="22" width="42" height="31" rx="15" fill="#E6DEC8" stroke="#15171A" stroke-width="1.75"/>' +
            '<path d="M40 23.5 L40.8 28.5 M44 23 L44 29.5 M48 23.5 L47.2 28.5" stroke="#9D9282" stroke-width="1.6" stroke-linecap="round"/>' +
            '<path d="M20 41 L26 42 M20 45 L26 44.5 M68 41 L62 42 M68 45 L62 44.5" stroke="#687078" stroke-width="1.3" stroke-linecap="round"/>' +
            '<circle cx="36" cy="40" r="4.6" fill="#FFFFFF" stroke="#15171A" stroke-width="1.5"/>' +
            '<circle cx="52" cy="40" r="4.6" fill="#FFFFFF" stroke="#15171A" stroke-width="1.5"/>' +
            '<circle class="lp-pet-pupil" data-eye="0" cx="36" cy="40" r="2.2" fill="#15171A"/>' +
            '<circle class="lp-pet-pupil" data-eye="1" cx="52" cy="40" r="2.2" fill="#15171A"/>' +
            '<circle class="lp-pet-pupil-glint" data-eye="0" cx="35.1" cy="39.1" r="0.7" fill="#FFFFFF"/>' +
            '<circle class="lp-pet-pupil-glint" data-eye="1" cx="51.1" cy="39.1" r="0.7" fill="#FFFFFF"/>' +
            '<path class="lp-pet-eyelid" d="M31 40 Q36 36.5 41 40 Q36 43.5 31 40 Z" fill="#E6DEC8" stroke="#15171A" stroke-width="1.35"/>' +
            '<path class="lp-pet-eyelid" d="M47 40 Q52 36.5 57 40 Q52 43.5 47 40 Z" fill="#E6DEC8" stroke="#15171A" stroke-width="1.35"/>' +
            '<polygon points="44,45.8 41.8,43.5 46.2,43.5" fill="#C27D70"/>' +
            '<path d="M40.5 47.4 Q42.2 49.4 44 47.4 Q45.8 49.4 47.5 47.4" stroke="#15171A" stroke-width="1.45" stroke-linecap="round"/>' +
          '</g>' +
        '</g>' +
      '</svg>'
    );
  }

  function safeStorageGet(key) {
    try {
      return window.localStorage.getItem(key);
    } catch (e) {
      return null;
    }
  }

  function safeStorageSet(key, value) {
    try {
      window.localStorage.setItem(key, value);
    } catch (e) {
      // Ignore private browsing quota errors
    }
  }

  function shuffleIndices(length, avoidFirst) {
    var arr = [];
    for (var i = 0; i < length; i++) {
      arr.push(i);
    }
    for (var j = arr.length - 1; j > 0; j--) {
      var k = Math.floor(Math.random() * (j + 1));
      var tmp = arr[j];
      arr[j] = arr[k];
      arr[k] = tmp;
    }
    if (length > 1 && arr[0] === avoidFirst) {
      var swapIdx = 1 + Math.floor(Math.random() * (length - 1));
      var first = arr[0];
      arr[0] = arr[swapIdx];
      arr[swapIdx] = first;
    }
    return arr;
  }

  function getNextQuote() {
    var lastRaw = safeStorageGet(STORAGE_QUOTE_LAST_KEY);
    var lastIdx = lastRaw !== null ? parseInt(lastRaw, 10) : -1;
    if (isNaN(lastIdx)) {
      lastIdx = -1;
    }

    var queue = [];
    var queueRaw = safeStorageGet(STORAGE_QUOTE_QUEUE_KEY);
    if (queueRaw) {
      try {
        var parsed = JSON.parse(queueRaw);
        if (Array.isArray(parsed)) {
          queue = parsed.filter(function (idx) {
            return typeof idx === 'number' && idx >= 0 && idx < HOME_QUOTES.length;
          });
        }
      } catch (e) {
        queue = [];
      }
    }

    if (queue.length === 0) {
      queue = shuffleIndices(HOME_QUOTES.length, lastIdx);
    }

    var nextIdx = queue.shift();
    if (nextIdx === lastIdx && HOME_QUOTES.length > 1) {
      queue.push(nextIdx);
      nextIdx = queue.shift();
    }

    safeStorageSet(STORAGE_QUOTE_LAST_KEY, String(nextIdx));
    safeStorageSet(STORAGE_QUOTE_QUEUE_KEY, JSON.stringify(queue));

    return HOME_QUOTES[nextIdx];
  }

  function initPetCompanion() {
    var mountEl = document.getElementById('lpPetCompanionRoot');
    if (!mountEl) {
      return;
    }

    var reducedMotionQuery = window.matchMedia
      ? window.matchMedia('(prefers-reduced-motion: reduce)')
      : null;

    function prefersReducedMotion() {
      return Boolean(reducedMotionQuery && reducedMotionQuery.matches);
    }

    // Build layer DOM cleanly without inline styles/scripts
    var layer = document.createElement('div');
    layer.className = 'lp-pet-layer';
    layer.setAttribute('aria-live', 'polite');

    // Movable pet actor
    var actor = document.createElement('button');
    actor.type = 'button';
    actor.className = 'lp-pet-actor is-idle';
    actor.setAttribute('aria-label', 'Thú cưng đồng hành LingoPrep — bấm để đổi lời nhắn');

    var shadow = document.createElement('span');
    shadow.className = 'lp-pet-shadow';
    shadow.setAttribute('aria-hidden', 'true');

    var stage = document.createElement('span');
    stage.className = 'lp-pet-stage';

    var flip = document.createElement('span');
    flip.className = 'lp-pet-flip';

    stage.appendChild(flip);
    actor.appendChild(shadow);
    actor.appendChild(stage);

    // Speech bubble
    var bubble = document.createElement('div');
    bubble.className = 'lp-pet-bubble';
    bubble.setAttribute('role', 'status');

    var bubbleText = document.createElement('p');
    bubbleText.className = 'lp-pet-bubble-text';

    var bubbleClose = document.createElement('button');
    bubbleClose.type = 'button';
    bubbleClose.className = 'lp-pet-bubble-close';
    bubbleClose.setAttribute('aria-label', 'Đóng lời nhắn');
    bubbleClose.innerHTML = '&times;';

    var bubbleArrow = document.createElement('span');
    bubbleArrow.className = 'lp-pet-bubble-arrow';
    bubbleArrow.setAttribute('aria-hidden', 'true');

    bubble.appendChild(bubbleText);
    bubble.appendChild(bubbleClose);
    bubble.appendChild(bubbleArrow);

    // Home anchor dock + <select>
    var dock = document.createElement('div');
    dock.className = 'lp-pet-dock';

    var dockDot = document.createElement('span');
    dockDot.className = 'lp-pet-dock-dot';
    dockDot.setAttribute('aria-hidden', 'true');

    var selectWrap = document.createElement('span');
    selectWrap.className = 'lp-pet-select-wrap';

    var select = document.createElement('select');
    select.id = 'lpPetSelect';
    select.className = 'lp-pet-select';
    select.setAttribute('aria-label', 'Chọn thú cưng đồng hành');

    Object.keys(PET_CATALOG).forEach(function (key) {
      var opt = document.createElement('option');
      opt.value = key;
      opt.textContent = PET_CATALOG[key].name;
      select.appendChild(opt);
    });

    var chevron = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
    chevron.setAttribute('class', 'lp-pet-select-chevron');
    chevron.setAttribute('viewBox', '0 0 12 12');
    chevron.setAttribute('fill', 'none');
    chevron.setAttribute('aria-hidden', 'true');
    chevron.innerHTML =
      '<path d="M3 4.5L6 7.5L9 4.5" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"/>';

    selectWrap.appendChild(select);
    selectWrap.appendChild(chevron);
    dock.appendChild(dockDot);
    dock.appendChild(selectWrap);

    layer.appendChild(actor);
    layer.appendChild(bubble);
    layer.appendChild(dock);
    mountEl.appendChild(layer);

    // State
    var savedPet = safeStorageGet(STORAGE_PET_KEY);
    var currentPetType = PET_CATALOG[savedPet] ? savedPet : 'cat';
    select.value = currentPetType;

    var state = {
      x: 0,
      y: 0,
      homeX: 0,
      homeY: 0,
      targetX: 0,
      targetY: 0,
      mode: 'idle', // 'idle' | 'moving' | 'returning'
      facing: -1, // -1 faces left toward hero content, 1 faces right
      headTilt: 0,
      mouseX: window.innerWidth * 0.45,
      mouseY: window.innerHeight * 0.45,
      hasMouseMoved: false,
      pupils: [
        { dx: 0, dy: 0 },
        { dx: 0, dy: 0 }
      ],
      bubbleVisible: false,
      autoReturnTimer: null,
      blinkTimer: null,
      lastFrameTime: 0
    };

    var pupilEls = [];
    var glintEls = [];

    function getHeaderHeight() {
      var header = document.querySelector('.lp-header');
      return header ? Math.ceil(header.getBoundingClientRect().height) : 62;
    }

    function getFooterHeight() {
      var footer = document.querySelector('.lp-footer');
      return footer ? Math.ceil(footer.getBoundingClientRect().height) : 44;
    }

    function getPetSize() {
      var rect = actor.getBoundingClientRect();
      if (rect.width > 0) {
        return rect.width;
      }
      return window.innerWidth <= 480 ? 56 : window.innerWidth <= 768 ? 62 : 78;
    }

    function adjustDockClearance() {
      var footerH = getFooterHeight();
      var minBottom = window.innerWidth <= 768 ? Math.max(56, footerH + 10) : Math.max(56, footerH + 12);
      dock.style.bottom = minBottom + 'px';
    }

    function computeSafeBounds() {
      var size = getPetSize();
      var half = size / 2;
      var headerH = getHeaderHeight();
      var footerH = getFooterHeight();
      var vw = window.innerWidth;
      var vh = window.innerHeight;

      return {
        minX: half + 14,
        maxX: Math.max(half + 14, vw - half - 14),
        minY: headerH + half + 14,
        maxY: Math.max(headerH + half + 14, vh - footerH - half - 12)
      };
    }

    function clampToSafeViewport(x, y) {
      var b = computeSafeBounds();
      return {
        x: Math.min(Math.max(x, b.minX), b.maxX),
        y: Math.min(Math.max(y, b.minY), b.maxY)
      };
    }

    function computeHomeAnchor() {
      adjustDockClearance();
      var dockRect = dock.getBoundingClientRect();
      var size = getPetSize();
      var rawX = dockRect.left + dockRect.width / 2;
      var rawY = dockRect.top - size * 0.5 - 4;
      var clamped = clampToSafeViewport(rawX, rawY);
      state.homeX = clamped.x;
      state.homeY = clamped.y;
    }

    function renderPetSvg(type, animateSwap) {
      flip.innerHTML = buildPetSvg(type);
      pupilEls = Array.prototype.slice.call(flip.querySelectorAll('.lp-pet-pupil'));
      glintEls = Array.prototype.slice.call(flip.querySelectorAll('.lp-pet-pupil-glint'));
      actor.setAttribute(
        'aria-label',
        PET_CATALOG[type].name + ' — thú cưng đồng hành LingoPrep, bấm để đổi lời nhắn'
      );

      if (animateSwap && !prefersReducedMotion()) {
        actor.classList.remove('is-swapping');
        void actor.offsetWidth;
        actor.classList.add('is-swapping');
        window.setTimeout(function () {
          actor.classList.remove('is-swapping');
        }, 360);
      }
    }

    function syncActorTransform() {
      actor.style.transform =
        'translate3d(' + state.x.toFixed(2) + 'px, ' + state.y.toFixed(2) + 'px, 0)';
      flip.style.setProperty('--pet-facing', String(state.facing));
      actor.style.setProperty('--pet-head-tilt', state.headTilt.toFixed(2) + 'deg');
    }

    function syncBubblePosition() {
      if (!state.bubbleVisible) {
        return;
      }

      var vw = window.innerWidth;
      var vh = window.innerHeight;
      var headerH = getHeaderHeight();
      var footerH = getFooterHeight();
      var petSize = getPetSize();
      var bubbleW = bubble.offsetWidth || 220;
      var bubbleH = bubble.offsetHeight || 54;
      var edgeMargin = 12;

      var petTop = state.y - petSize * 0.5;
      var petBottom = state.y + petSize * 0.5;

      // Prefer above pet head; flip below if too close to top header
      var placeBelow = petTop - BUBBLE_GAP_PX - bubbleH < headerH + 8;
      var bubbleY;

      if (placeBelow) {
        bubble.classList.add('is-below');
        bubbleY = Math.min(petBottom + BUBBLE_GAP_PX, vh - footerH - bubbleH - 8);
      } else {
        bubble.classList.remove('is-below');
        bubbleY = Math.max(headerH + 8, petTop - BUBBLE_GAP_PX - bubbleH);
      }

      // Center horizontally over pet, then clamp cleanly inside viewport
      var desiredX = state.x - bubbleW / 2;
      var bubbleX = Math.min(Math.max(desiredX, edgeMargin), Math.max(edgeMargin, vw - bubbleW - edgeMargin));

      // Keep arrow aimed accurately at pet head center even when clamped
      var arrowOffset = state.x - bubbleX;
      var clampedArrow = Math.min(Math.max(arrowOffset, 16), bubbleW - 16);

      bubble.style.setProperty('--arrow-x', clampedArrow.toFixed(1) + 'px');
      bubble.style.transform =
        'translate3d(' + bubbleX.toFixed(2) + 'px, ' + bubbleY.toFixed(2) + 'px, 0)';
    }

    function showBubble(message) {
      bubbleText.textContent = message;
      state.bubbleVisible = true;
      bubble.classList.add('is-visible');
      bubble.classList.remove('is-entering');
      void bubble.offsetWidth;
      bubble.classList.add('is-entering');
      syncBubblePosition();
    }

    function hideBubble() {
      state.bubbleVisible = false;
      bubble.classList.remove('is-visible', 'is-entering');
    }

    function setMovementMode(nextMode) {
      state.mode = nextMode;
      var running = nextMode === 'moving' || nextMode === 'returning';
      actor.classList.toggle('is-running', running);
      actor.classList.toggle('is-idle', !running);
    }

    function clearAutoReturnTimer() {
      if (state.autoReturnTimer !== null) {
        window.clearTimeout(state.autoReturnTimer);
        state.autoReturnTimer = null;
      }
    }

    function scheduleAutoReturn() {
      clearAutoReturnTimer();
      state.autoReturnTimer = window.setTimeout(function () {
        state.autoReturnTimer = null;
        computeHomeAnchor();
        var distToHome = Math.hypot(state.homeX - state.x, state.homeY - state.y);
        if (distToHome < 3) {
          state.x = state.homeX;
          state.y = state.homeY;
          setMovementMode('idle');
          syncActorTransform();
          syncBubblePosition();
          return;
        }

        state.targetX = state.homeX;
        state.targetY = state.homeY;
        var dx = state.targetX - state.x;
        if (Math.abs(dx) > 2) {
          state.facing = dx >= 0 ? 1 : -1;
        }

        if (prefersReducedMotion()) {
          state.x = state.homeX;
          state.y = state.homeY;
          setMovementMode('idle');
          syncActorTransform();
          syncBubblePosition();
        } else {
          setMovementMode('returning');
        }
      }, AUTO_RETURN_DELAY_MS);
    }

    function spawnClickRipple(x, y) {
      if (prefersReducedMotion()) {
        return;
      }
      var mark = document.createElement('span');
      mark.className = 'lp-pet-click-mark';
      mark.style.left = x + 'px';
      mark.style.top = y + 'px';
      layer.appendChild(mark);
      window.setTimeout(function () {
        if (mark.parentNode) {
          mark.parentNode.removeChild(mark);
        }
      }, 500);
    }

    function movePetTo(clientX, clientY) {
      clearAutoReturnTimer();
      var clamped = clampToSafeViewport(clientX, clientY);
      state.targetX = clamped.x;
      state.targetY = clamped.y;

      spawnClickRipple(clamped.x, clamped.y);

      var dx = state.targetX - state.x;
      if (Math.abs(dx) > 2) {
        state.facing = dx >= 0 ? 1 : -1;
      }

      if (prefersReducedMotion()) {
        state.x = state.targetX;
        state.y = state.targetY;
        setMovementMode('idle');
        syncActorTransform();
        syncBubblePosition();
      } else {
        setMovementMode('moving');
      }

      scheduleAutoReturn();
    }

    function updateEyes() {
      var petDef = PET_CATALOG[currentPetType];
      if (!petDef || pupilEls.length === 0) {
        return;
      }

      var petSize = getPetSize();
      var scale = petSize / 88;
      var petLeft = state.x - petSize / 2;
      var petTop = state.y - petSize / 2;

      for (var i = 0; i < petDef.eyes.length; i++) {
        var eye = petDef.eyes[i];
        // Account for horizontal flip when calculating world position of each eye socket
        var worldSvgX = state.facing === -1 ? 88 - eye.cx : eye.cx;
        var eyeWorldX = petLeft + worldSvgX * scale;
        var eyeWorldY = petTop + eye.cy * scale;

        var dxWorld = state.mouseX - eyeWorldX;
        var dyWorld = state.mouseY - eyeWorldY;
        var dist = Math.hypot(dxWorld, dyWorld);
        var angle = Math.atan2(dyWorld, dxWorld);

        var strength = Math.min(1, dist / 85);
        var radius = PUPIL_MAX_RADIUS * strength;

        // Convert world offset into SVG local coordinates (compensating for scaleX flip)
        var targetDx = Math.cos(angle) * radius * state.facing;
        var targetDy = Math.sin(angle) * radius;

        var lerpFactor = prefersReducedMotion() ? 1 : 0.24;
        state.pupils[i].dx += (targetDx - state.pupils[i].dx) * lerpFactor;
        state.pupils[i].dy += (targetDy - state.pupils[i].dy) * lerpFactor;

        var px = eye.cx + state.pupils[i].dx;
        var py = eye.cy + state.pupils[i].dy;

        if (pupilEls[i]) {
          pupilEls[i].setAttribute('cx', px.toFixed(2));
          pupilEls[i].setAttribute('cy', py.toFixed(2));
        }
        if (glintEls[i]) {
          glintEls[i].setAttribute('cx', (px - 0.85).toFixed(2));
          glintEls[i].setAttribute('cy', (py - 0.85).toFixed(2));
        }
      }
    }

    function updateIdleOrientation() {
      if (state.mode !== 'idle' || !state.hasMouseMoved) {
        state.headTilt *= 0.85;
        return;
      }

      var dx = state.mouseX - state.x;
      if (dx < -20) {
        state.facing = -1;
      } else if (dx > 20) {
        state.facing = 1;
      }

      if (prefersReducedMotion()) {
        state.headTilt = 0;
        return;
      }

      var dy = state.mouseY - state.y;
      var angleDeg = Math.atan2(dy, Math.abs(dx) + 80) * (180 / Math.PI);
      var clampedTilt = Math.max(-4.5, Math.min(4.5, angleDeg * 0.22));
      state.headTilt += (clampedTilt - state.headTilt) * 0.14;
    }

    function stepAnimation(now) {
      if (!state.lastFrameTime) {
        state.lastFrameTime = now;
      }
      var dt = Math.min((now - state.lastFrameTime) / 1000, 0.05);
      state.lastFrameTime = now;

      if (state.mode === 'moving' || state.mode === 'returning') {
        var dx = state.targetX - state.x;
        var dy = state.targetY - state.y;
        var dist = Math.hypot(dx, dy);

        var baseSpeed =
          window.innerWidth <= 768 ? MOBILE_SPEED_PX_PER_SEC : DESKTOP_SPEED_PX_PER_SEC;
        // Subtle ease-out in the final 24px for grounded arrival while staying constant speed across distance
        var speed = dist < 24 ? Math.max(90, baseSpeed * (dist / 24)) : baseSpeed;
        var step = speed * dt;

        if (dist <= step || dist < 1.5) {
          state.x = state.targetX;
          state.y = state.targetY;
          setMovementMode('idle');
        } else {
          state.x += (dx / dist) * step;
          state.y += (dy / dist) * step;
          if (Math.abs(dx) > 1.5) {
            state.facing = dx >= 0 ? 1 : -1;
          }
        }
        state.headTilt = 0;
      } else {
        updateIdleOrientation();
      }

      syncActorTransform();
      updateEyes();
      syncBubblePosition();

      window.requestAnimationFrame(stepAnimation);
    }

    function scheduleNextBlink() {
      var delay = 3100 + Math.random() * 2600;
      state.blinkTimer = window.setTimeout(function () {
        if (state.mode === 'idle' && !prefersReducedMotion()) {
          actor.classList.add('is-blinking');
          window.setTimeout(function () {
            actor.classList.remove('is-blinking');
          }, 135);
        }
        scheduleNextBlink();
      }, delay);
    }

    // Event: Mouse tracking
    window.addEventListener(
      'mousemove',
      function (event) {
        state.mouseX = event.clientX;
        state.mouseY = event.clientY;
        state.hasMouseMoved = true;
      },
      { passive: true }
    );

    // Event: Click anywhere on empty space to summon pet
    document.addEventListener('click', function (event) {
      if (event.button !== 0 || event.defaultPrevented) {
        return;
      }
      var target = event.target;
      if (!target || typeof target.closest !== 'function') {
        return;
      }
      if (target.closest(INTERACTIVE_IGNORE_SELECTOR)) {
        return;
      }
      if (window.getSelection && window.getSelection().toString().trim().length > 0) {
        return;
      }

      movePetTo(event.clientX, event.clientY);
    });

    // Event: Click directly on pet -> happy bounce + next quote
    actor.addEventListener('click', function (event) {
      event.stopPropagation();
      if (!prefersReducedMotion()) {
        actor.classList.remove('is-bouncing');
        void actor.offsetWidth;
        actor.classList.add('is-bouncing');
        window.setTimeout(function () {
          actor.classList.remove('is-bouncing');
        }, 440);
      }
      showBubble(getNextQuote());
    });

    // Event: Close bubble
    bubbleClose.addEventListener('click', function (event) {
      event.stopPropagation();
      hideBubble();
    });

    // Event: Pet selector change
    select.addEventListener('change', function () {
      var chosen = select.value;
      if (!PET_CATALOG[chosen]) {
        return;
      }
      currentPetType = chosen;
      safeStorageSet(STORAGE_PET_KEY, chosen);
      renderPetSvg(chosen, true);
      showBubble(PET_CATALOG[chosen].greeting);
    });

    // Event: Responsive resize
    window.addEventListener('resize', function () {
      var wasAtHome =
        state.mode === 'idle' &&
        Math.hypot(state.x - state.homeX, state.y - state.homeY) < 12;

      computeHomeAnchor();

      if (wasAtHome) {
        state.x = state.homeX;
        state.y = state.homeY;
      } else {
        var clamped = clampToSafeViewport(state.x, state.y);
        state.x = clamped.x;
        state.y = clamped.y;
        if (state.mode === 'returning') {
          state.targetX = state.homeX;
          state.targetY = state.homeY;
        }
      }

      syncActorTransform();
      syncBubblePosition();
    });

    // Initial mount & positioning
    renderPetSvg(currentPetType, false);
    computeHomeAnchor();
    state.x = state.homeX;
    state.y = state.homeY;
    syncActorTransform();

    // Open homepage quote automatically
    window.requestAnimationFrame(function () {
      computeHomeAnchor();
      state.x = state.homeX;
      state.y = state.homeY;
      syncActorTransform();
      showBubble(getNextQuote());
      window.requestAnimationFrame(stepAnimation);
    });

    scheduleNextBlink();
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', initPetCompanion);
  } else {
    initPetCompanion();
  }
})();
