(function (w, d) {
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
