const navElement = $('.navbarCollapse'); 
    const currentUrl = window.location.pathname; 

    navElement.find('a.rm-sidebar-item').each(function() { 
        const link = $(this); 
        const href = link.attr('href'); 

        if(href === currentUrl){ 
            link.addClass('active'); 
        }
        else{ 
            link.removeClass('active');
        }
    }); 


    // LANGUAGE SELECTION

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
    