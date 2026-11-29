// Safari runs this on the open page when "Wishlist" is chosen in the share sheet
// (NSExtensionJavaScriptPreprocessingFile). It hands the share extension the page as the user sees it,
// captured exactly like the web app's bookmarklet does.
//
// capturePage is a copy of PAGE_CAPTURE_SOURCE in frontend/src/app/core/page-capture.ts;
// frontend/scripts/page-capture.test.mjs fails when the two differ.
var capturePage = function (doc, max) {
  var parts = [];
  var used = 0;
  var add = function (html) {
    if (html && used + html.length <= max) {
      parts.push(html);
      used += html.length;
    }
  };
  var escape = function (text) {
    return String(text || '').replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
  };
  var each = function (selector, take) {
    var list = doc.querySelectorAll(selector);
    for (var i = 0; i < list.length; i++) take(list[i]);
  };
  var first = function (root, selector) {
    var el = root.querySelector(selector);
    return el ? el.outerHTML : '';
  };
  add('<title>' + escape(doc.title) + '</title>');
  each('meta[property],meta[name],meta[itemprop],link[rel="image_src"],link[rel="canonical"]', function (el) {
    add(el.outerHTML);
  });
  each('#productTitle,#landingImage,#imgBlkFront,#ebooksImgBlkFront,#priceblock_ourprice,#priceblock_dealprice,#price_inside_buybox', function (el) {
    add(el.outerHTML);
  });
  each('#corePrice_feature_div,#corePriceDisplay_desktop_feature_div', function (el) {
    add('<div id="' + el.id + '">' + first(el, '.a-offscreen') + '</div>');
  });
  add(first(doc, '[itemprop="price"]'));
  add(first(doc, '[itemprop="priceCurrency"]'));
  var product = doc.querySelector('[itemtype*="schema.org/Product"]');
  if (product) {
    add('<div itemscope itemtype="https://schema.org/Product">' + first(product, '[itemprop="name"]') + first(product, '[itemprop="image"]') + '</div>');
  }
  each('script[type="application/ld+json"]', function (el) {
    add('<script type="application/ld+json">' + el.textContent + '</script>');
  });
  return '<!doctype html><html><head>' + parts.join('') + '</head><body></body></html>';
};

var ExtensionPreprocessingClass = function () {};

ExtensionPreprocessingClass.prototype = {
  run: function (parameters) {
    var html = '';
    try {
      html = capturePage(document, 100000);
    } catch (e) {}
    parameters.completionFunction({ url: document.URL, title: document.title, html: html });
  },
};

var ExtensionPreprocessingJS = new ExtensionPreprocessingClass();
