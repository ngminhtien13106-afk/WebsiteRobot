
document.addEventListener("DOMContentLoaded", function () {
    // Mobile navigation toggle (#lpNavToggle -> #lpNavMenu)
    const navToggle = document.getElementById("lpNavToggle");
    const navMenu = document.getElementById("lpNavMenu");

    if (navToggle && navMenu) {
        navToggle.addEventListener("click", function () {
            const isOpen = navMenu.classList.toggle("is-open");
            navToggle.setAttribute("aria-expanded", isOpen ? "true" : "false");
        });

        navMenu.querySelectorAll("a.lp-nav-item").forEach(function (link) {
            link.addEventListener("click", function () {
                navMenu.classList.remove("is-open");
                navToggle.setAttribute("aria-expanded", "false");
            });
        });
    }

    // Active menu state
    const currentUrlMenu = window.location.pathname;
    if (navMenu) {
        navMenu.querySelectorAll("a.lp-nav-item").forEach(function (link) {
            const href = link.getAttribute("href");
            const isViewingChat = currentUrlMenu.startsWith("/page/conversation/view/") && href === "/chat";
            const isExactMatch = href === currentUrlMenu;
            link.classList.toggle("is-active", isExactMatch || isViewingChat);
        });
    }

    // Chỉ gắn bộ chọn ngôn ngữ ở đây khi không có chatRobot-control.js quản lý (#chatInputForm)
    if (!document.getElementById("chatInputForm") && typeof window.jQuery !== "undefined") {
        const languageOptions = $(".language-option");
        const savedLanguage = localStorage.getItem("responseLanguage") || "English";

        languageOptions.each(function () {
            const option = $(this);
            option.toggleClass("active", option.data("language") === savedLanguage);
        });

        languageOptions.on("click", function () {
            const selectedLanguage = $(this).data("language");
            localStorage.setItem("responseLanguage", selectedLanguage);
            languageOptions.removeClass("active");
            $(this).addClass("active");
        });
    }
});