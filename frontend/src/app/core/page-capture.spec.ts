import { ADD_PATH, bookmarkletUrl, PAGE_CAPTURE_SOURCE, parseAddRequest, scrapeInput } from './page-capture';

const capture = new Function(`return (${PAGE_CAPTURE_SOURCE});`)() as (doc: Document, max: number) => string;

function shopPage(body: string, head = ''): Document {
  const doc = document.implementation.createHTMLDocument('Shop | Great Lamp');
  doc.head.insertAdjacentHTML('beforeend', head);
  doc.body.innerHTML = body;
  return doc;
}

describe('page capture', () => {
  it('copies what the scraper reads and leaves the rest of the page behind', () => {
    const doc = shopPage(
      `<nav>${'<a href="/x">menu</a>'.repeat(50)}</nav>
       <span id="productTitle">Great Lamp</span>
       <div id="corePrice_feature_div"><span class="a-price"><span class="a-offscreen">49,90 €</span></span><p>noise</p></div>
       <div itemscope itemtype="https://schema.org/Product"><h1 itemprop="name">Microdata Lamp</h1><img itemprop="image" src="/m.jpg"></div>`,
      `<meta property="og:image" content="https://img.example/lamp.jpg">
       <script type="application/ld+json">{"@type":"Product","name":"Lamp & Co"}</script>
       <script>var tracking = 1;</script>`,
    );
    const html = capture(doc, 100_000);
    expect(html).toContain('<title>Shop | Great Lamp</title>');
    expect(html).toContain('og:image');
    expect(html).toContain('{"@type":"Product","name":"Lamp & Co"}');
    expect(html).toContain('<span id="productTitle">Great Lamp</span>');
    expect(html).toContain('<div id="corePrice_feature_div"><span class="a-offscreen">49,90 €</span></div>');
    expect(html).toContain('itemprop="name"');
    expect(html).not.toContain('menu');
    expect(html).not.toContain('tracking');
  });

  it('escapes the page title and stays within the size limit', () => {
    const doc = shopPage('', `<script type="application/ld+json">${'x'.repeat(5000)}</script>`);
    doc.title = '<b>Bold</b> & co';
    const html = capture(doc, 1000);
    expect(html).toContain('<title>&lt;b&gt;Bold&lt;/b&gt; &amp; co</title>');
    expect(html).not.toContain('xxxx');
  });
});

describe('bookmarklet', () => {
  const url = bookmarkletUrl('https://wishlist.example');

  it('is a single-line javascript: URL', () => {
    expect(url.startsWith('javascript:')).toBe(true);
    expect(url).not.toMatch(/[\n\r]/);
  });

  it('opens the add page with the current address and the captured page', () => {
    const open = vi.spyOn(window, 'open').mockReturnValue({} as Window);
    try {
      new Function(decodeURIComponent(url.slice('javascript:'.length)))();
      const target = open.mock.calls[0]![0] as string;
      expect(target.startsWith(`https://wishlist.example${ADD_PATH}#`)).toBe(true);
      const request = parseAddRequest('', target.slice(target.indexOf('#')));
      expect(request?.url).toBe(window.location.href);
      expect(request?.page).toContain('<title>');
    } finally {
      open.mockRestore();
    }
  });
});

describe('add requests', () => {
  it('reads bookmarklet fragments and share-target queries', () => {
    expect(parseAddRequest('', '#url=https%3A%2F%2Fshop.example%2Fp&page=%3Ctitle%3EX%3C%2Ftitle%3E')).toEqual({
      url: 'https://shop.example/p',
      page: '<title>X</title>',
      text: null,
    });
    expect(parseAddRequest('?title=Lamp&text=Look+at+this&url=https://shop.example/p', '')).toEqual({
      url: 'https://shop.example/p',
      page: null,
      text: 'Lamp Look at this',
    });
    expect(parseAddRequest('', '')).toBeNull();
  });

  it('sends the shared text along with the link once', () => {
    expect(scrapeInput({ url: 'https://s.example/p', page: null, text: 'Lamp' })).toBe('Lamp https://s.example/p');
    expect(scrapeInput({ url: 'https://s.example/p', page: null, text: 'Lamp https://s.example/p' })).toBe(
      'Lamp https://s.example/p',
    );
    expect(scrapeInput({ url: null, page: null, text: 'Lamp' })).toBe('Lamp');
  });
});
