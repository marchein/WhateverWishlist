/** The few HTML operations the scraper needs: parse, select, read text and attributes. */
import { selectAll } from 'css-select';
import { hasChildren, type AnyNode, type Document, type Element, type ParentNode } from 'domhandler';
import { textContent } from 'domutils';
import { parse } from 'parse5';
import { adapter } from 'parse5-htmlparser2-tree-adapter';

export interface Page {
  /** All matching elements in document order. */
  all: (selector: string) => Element[];
  /** An attribute of the first match. */
  attr: (selector: string, name: string) => string | undefined;
  /** Text of the first match, or '' without one. */
  text: (selector: string) => string;
}

/** Real pages stay far below this; searching deeper trees gets quadratically slower and would block the API. */
const MAX_DEPTH = 1000;

/** Reads HTML the way browsers do, including broken markup. Absurdly nested pages count as empty. */
function parseHtml(html: string): Document {
  const document: Document = parse(html, { treeAdapter: adapter });
  let level: ParentNode[] = [document];
  for (let depth = 0; level.length; depth++) {
    if (depth > MAX_DEPTH) return parse('', { treeAdapter: adapter });
    level = level.flatMap((node) => node.children.filter(hasChildren));
  }
  return document;
}

export function loadPage(html: string): Page {
  const document = parseHtml(html);
  const all = (selector: string) => selectAll<AnyNode, Element>(selector, document);
  return {
    all,
    attr: (selector, name) => all(selector)[0]?.attribs[name],
    text: (selector) => {
      const element = all(selector)[0];
      return element ? textContent(element) : '';
    },
  };
}

/** Removes tags and resolves entities in text that may contain HTML. */
export const plainText = (html: string): string => textContent(parseHtml(html));
