
// Ngôn ngữ robot trả lời


const languageOptions = $('.language-option');

// Khôi phục ngôn ngữ đã chọn
const savedLanguage =
    localStorage.getItem('responseLanguage') || 'English';

// Cập nhật trạng thái active
languageOptions.each(function() {

    const option = $(this);

    if (option.data('language') === savedLanguage) {
        option.addClass('active');
    } else {
        option.removeClass('active');
    }

});

// Xử lý khi người dùng chọn ngôn ngữ
languageOptions.on('click', function() {

    const selectedLanguage = $(this).data('language');

    // Lưu ngôn ngữ vào LocalStorage
    localStorage.setItem(
        'responseLanguage',
        selectedLanguage
    );

    // Cập nhật active
    languageOptions.removeClass('active');

    $(this).addClass('active');

    console.log('Selected language:', selectedLanguage);

});
  
// Nhận Diện Ngôn Ngữ Nói


const speakLanguageOptions = $('.language-option-speak');

const savedSpeakLanguage =
    localStorage.getItem('speakLanguage') || 'auto';

window.selectedSpeakLanguage = savedSpeakLanguage;

// Khôi phục trạng thái active
speakLanguageOptions.each(function () {
    const option = $(this);

    if (option.data('language') === savedSpeakLanguage) {
        option.addClass('active');
    } else {
        option.removeClass('active');
    }
});

// Khi người dùng chọn ngôn ngữ
speakLanguageOptions.on('click', function () {
    const selectedLanguage = $(this).data('language');

    localStorage.setItem('speakLanguage', selectedLanguage);
    window.selectedSpeakLanguage = selectedLanguage;

    speakLanguageOptions.removeClass('active');
    $(this).addClass('active');

    console.log('Selected speak language:', selectedLanguage);
});

// active menu

const menuOptions = $('.lp-nav-links');

    const currentUrlMenu = window.location.pathname; 

    menuOptions.find('a.lp-nav-item').each(function() { 
        const link = $(this); 
        const href = link.attr('href'); 

        if(href === currentUrlMenu){ 
            link.addClass('is-active'); 
        }
        else{ 
            link.removeClass('is-active');
        }
    });