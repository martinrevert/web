(function (w, d) {
  // Load Google Fonts non-blocking after initial paint (eliminates render-blocking stylesheet)
  var fontLink = d.createElement('link');
  fontLink.rel = 'stylesheet';
  fontLink.href = 'https://fonts.googleapis.com/css2?family=Inter:wght@400;600;700&family=Space+Grotesk:wght@600;700&display=swap';
  d.head.appendChild(fontLink);

  if (w.location && w.location.pathname && w.location.pathname.indexOf('/admin') === 0) {
    return;
  }

  // Google Analytics 4 (GA4) — G-908FHNE0CR
  var gaId = 'G-908FHNE0CR';
  w.dataLayer = w.dataLayer || [];
  w.gtag = function () { w.dataLayer.push(arguments); };
  w.gtag('js', new Date());
  w.gtag('config', gaId);

  var gaScript = d.createElement('script');
  gaScript.async = true;
  gaScript.src = 'https://www.googletagmanager.com/gtag/js?id=' + gaId;
  d.head.appendChild(gaScript);
})(window, document);
