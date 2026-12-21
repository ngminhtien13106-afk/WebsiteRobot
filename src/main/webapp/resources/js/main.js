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
    