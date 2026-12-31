(() => {
    // The address already says which version it is, so the phone may keep the script. Only without that it has to be loaded anew.
    const main = document.currentScript.src;
    const deferred = main.includes('?') ? '&deferred=true' : `?deferred=true&ts=${Date.now()}`;
    const scripts = [
        '/native/nativeVideo.js',
        '/native/nativeshell.js',
        '/native/EventEmitter.js',
        main.concat(deferred)
    ];
    for (const script of scripts) {
        const scriptElement = document.createElement('script');
        scriptElement.src = script;
        scriptElement.charset = 'utf-8';
        scriptElement.setAttribute('defer', '');
        document.body.appendChild(scriptElement);
    }
    document.currentScript.remove();
})();
