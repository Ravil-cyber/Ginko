// Blocks network access past interception and CSP; mirrors PageGuard, plus XML (prefixed names, DTD subsets),
// which only script-inserted markup can reach.
// Templates share this realm and may change any built-in later, so the checks rely only on what is captured
// here, and convert each argument once, handing exactly that value to the native function.
(() => {
  'use strict';
  for (const name of ['RTCPeerConnection', 'webkitRTCPeerConnection', 'RTCDataChannel']) {
    delete window[name];
  }

  const { apply, getOwnPropertyDescriptor } = Reflect;
  const call = (method) => (self, ...args) => apply(method, self, args);
  const toLowerCase = call(String.prototype.toLowerCase);
  const includes = call(String.prototype.includes);
  const indexOf = call(String.prototype.indexOf);
  const lastIndexOf = call(String.prototype.lastIndexOf);
  const slice = call(String.prototype.slice);
  const ownerOf = call(WeakMap.prototype.get);
  const setOwner = call(WeakMap.prototype.set);
  const getter = (prototype, name) => call(getOwnPropertyDescriptor(prototype, name).get);
  // Native getters check the real type, whatever the prototype chain says.
  const read = (get, value) => {
    try {
      return get(value);
    } catch {
      return undefined;
    }
  };
  const linkRel = getter(HTMLLinkElement.prototype, 'rel');
  const scriptType = getter(HTMLScriptElement.prototype, 'type');
  const attrName = getter(Attr.prototype, 'name');
  const attrValue = getter(Attr.prototype, 'value');
  const attrNamespace = getter(Attr.prototype, 'namespaceURI');
  const attrOwner = getter(Attr.prototype, 'ownerElement');

  // As WebIDL converts arguments: ToString, and null for null or undefined where null is allowed.
  const text = (value) => `${value}`;
  const nullableText = (value) => (value === null || value === undefined ? null : text(value));
  // textContent and nodeValue treat null as the empty string.
  const textOrEmpty = (value) => (value === null || value === undefined ? '' : text(value));
  const texts = (count) => (value, index) => (index < count ? text(value) : value);
  const asIs = (value) => value;

  const HINTS = { __proto__: null, preconnect: true, 'dns-prefetch': true, prerender: true };
  const FRAMES = {
    __proto__: null,
    iframe: 'xmp',
    frame: 'x-frame',
    frameset: 'x-frameset',
    fencedframe: 'x-fencedframe',
    object: 'x-object',
    embed: 'x-embed',
  };
  const isSpace = (char) => char === '\t' || char === '\n' || char === '\f' || char === '\r' || char === ' ';
  // Character references could hide a hint.
  const isHint = (rel) => {
    if (includes(rel, '&')) return true;
    for (let start = 0, end = 0; end <= rel.length; end++) {
      if (end < rel.length && !isSpace(rel[end])) continue;
      if (toLowerCase(slice(rel, start, end)) in HINTS) return true;
      start = end + 1;
    }
    return false;
  };
  const isRules = (type) => includes(type, '&') || includes(toLowerCase(type), 'speculationrules');
  // In XML, a prefixed name like h:iframe is a frame too.
  const localName = (name) => toLowerCase(slice(name, lastIndexOf(name, ':') + 1));
  const isFrame = (name) => name in FRAMES;

  const nameEnd = (html, from, end) => {
    let index = from;
    while (index < end && !isSpace(html[index]) && html[index] !== '/' && html[index] !== '>') index++;
    return index;
  };
  // A tag that does not close before end, the next "<", could hide the attribute, so it counts as having it.
  const hasAttribute = (html, from, end, wanted, test) => {
    let index = from;
    for (;;) {
      while (index < end && (isSpace(html[index]) || html[index] === '/')) index++;
      if (index >= end) return true;
      if (html[index] === '>') return false;
      // A leading "=" is part of the name, as in the HTML tokenizer.
      const nameStart = index++;
      while (index < end && !isSpace(html[index]) && html[index] !== '/' && html[index] !== '>' && html[index] !== '=') index++;
      const name = toLowerCase(slice(html, nameStart, index));
      while (index < end && isSpace(html[index])) index++;
      let value = '';
      if (index < end && html[index] === '=') {
        index++;
        while (index < end && isSpace(html[index])) index++;
        const quote = index < end ? html[index] : '';
        if (quote === '"' || quote === "'") {
          index++;
          const valueStart = index;
          while (index < end && html[index] !== quote) index++;
          if (index >= end) return true;
          value = slice(html, valueStart, index);
          index++;
        } else {
          const valueStart = index;
          while (index < end && !isSpace(html[index]) && html[index] !== '>') index++;
          value = slice(html, valueStart, index);
        }
      }
      if (name === wanted && test(value)) return true;
    }
  };
  // An internal DTD subset declares entities and default attributes, which XML parsers turn into markup.
  const hasSubset = (html, from, end) => {
    for (let index = from; index < end; index++) {
      const char = html[index];
      if (char === '>') return false;
      if (char === '[') return true;
      if (char === '"' || char === "'") {
        index++;
        while (index < end && html[index] !== char) index++;
      }
    }
    return true;
  };
  // Every tag counts, even in scripts, styles and comments, and XML names need not start with an ASCII letter.
  const markup = (input) => {
    const html = text(input);
    let result = '';
    let copied = 0;
    let open = indexOf(html, '<');
    while (open >= 0) {
      const next = indexOf(html, '<', open + 1);
      // Every scan stops at the next "<", so each character is read about once.
      const end = next < 0 ? html.length : next;
      const closing = html[open + 1] === '/';
      const nameStart = open + (closing ? 2 : 1);
      const afterName = nameEnd(html, nameStart, end);
      const name = localName(slice(html, nameStart, afterName));
      let replacement = null;
      if (isFrame(name)) {
        replacement = FRAMES[name];
      } else if (!closing && name === 'link' && hasAttribute(html, afterName, end, 'rel', isHint)) {
        replacement = 'meta';
      } else if (!closing && name === 'script' && hasAttribute(html, afterName, end, 'type', isRules)) {
        replacement = 'script type="text/plain"';
      } else if (!closing && name === '!doctype' && hasSubset(html, afterName, end)) {
        replacement = '!x-doctype';
      }
      if (replacement !== null) {
        result += slice(html, copied, nameStart) + replacement;
        copied = afterName;
      }
      open = next;
    }
    return result + slice(html, copied);
  };

  // CSP requires Trusted Types and allows only this policy.
  trustedTypes.createPolicy('default', {
    createHTML: markup,
    createScript: (script) => script,
    createScriptURL: (url) => url,
  });

  const isLink = (node) => read(linkRel, node) !== undefined;
  const isScript = (node) => read(scriptType, node) !== undefined;
  const isAttr = (node) => read(attrName, node) !== undefined;
  const refused = (element, name, value) => {
    const attribute = toLowerCase(name);
    return (attribute === 'rel' && isLink(element) && isHint(value)) ||
      (attribute === 'type' && isScript(element) && isRules(value));
  };
  const unnamespaced = (namespace) => namespace === null || namespace === '';
  // Read through the native getters: an Attr's own properties could say anything.
  const attrRefused = (element, attr, value) => unnamespaced(attrNamespace(attr)) && refused(element, attrName(attr), value);
  const nodeRefused = (element, args) => args.length > 0 && isAttr(args[0]) && attrRefused(element, args[0], attrValue(args[0]));
  const valueRefused = (node, value) => isAttr(node) && attrRefused(attrOwner(node), node, value);
  const never = () => false;
  const always = () => true;

  // Non-configurable so templates cannot restore the originals.
  const lock = (target, name, descriptor) => Object.defineProperty(target, name, { ...descriptor, configurable: false });
  const guardMethod = (target, name, prepare, refuse) => {
    const original = target[name];
    lock(target, name, {
      value(...args) {
        for (let index = 0; index < args.length; index++) args[index] = prepare(args[index], index);
        return refuse(this, args) ? undefined : apply(original, this, args);
      },
      writable: false,
      enumerable: true,
    });
  };
  const guardSetter = (target, name, prepare, refuse) => {
    const { get, set, enumerable } = getOwnPropertyDescriptor(target, name);
    lock(target, name, {
      get,
      set(value) {
        const prepared = prepare(value);
        if (!refuse(this, prepared)) apply(set, this, [prepared]);
      },
      enumerable,
    });
  };
  // Remembers the element behind a NamedNodeMap or DOMTokenList, which nothing else reveals.
  const owners = new WeakMap();
  const track = (target, name, refuse) => {
    const { get, set, enumerable } = getOwnPropertyDescriptor(target, name);
    lock(target, name, {
      get() {
        const value = apply(get, this, []);
        setOwner(owners, value, this);
        return value;
      },
      set: set && function (value) {
        const prepared = text(value);
        if (!refuse(this, prepared)) apply(set, this, [prepared]);
      },
      enumerable,
    });
  };

  guardMethod(Element.prototype, 'setAttribute', texts(2), (element, args) => args.length > 1 && refused(element, args[0], args[1]));
  guardMethod(
    Element.prototype,
    'setAttributeNS',
    (value, index) => (index === 0 ? nullableText(value) : index < 3 ? text(value) : value),
    (element, args) => args.length > 2 && unnamespaced(args[0]) && refused(element, args[1], args[2]),
  );
  guardMethod(Element.prototype, 'setAttributeNode', asIs, nodeRefused);
  guardMethod(Element.prototype, 'setAttributeNodeNS', asIs, nodeRefused);
  track(Element.prototype, 'attributes');
  guardMethod(NamedNodeMap.prototype, 'setNamedItem', asIs, (map, args) => nodeRefused(ownerOf(owners, map), args));
  guardMethod(NamedNodeMap.prototype, 'setNamedItemNS', asIs, (map, args) => nodeRefused(ownerOf(owners, map), args));
  guardSetter(Attr.prototype, 'value', text, valueRefused);
  guardSetter(Node.prototype, 'nodeValue', textOrEmpty, valueRefused);
  guardSetter(Node.prototype, 'textContent', textOrEmpty, valueRefused);
  guardSetter(HTMLLinkElement.prototype, 'rel', text, (link, value) => isHint(value));
  guardSetter(HTMLScriptElement.prototype, 'type', text, (script, value) => isRules(value));
  track(HTMLLinkElement.prototype, 'relList', (link, value) => isHint(value));
  const ofLink = (list) => isLink(ownerOf(owners, list));
  const anyHint = (args) => {
    for (let index = 0; index < args.length; index++) if (isHint(args[index])) return true;
    return false;
  };
  guardMethod(DOMTokenList.prototype, 'add', text, (list, args) => ofLink(list) && anyHint(args));
  // Without force, or with a true one, toggle may add the token.
  guardMethod(
    DOMTokenList.prototype,
    'toggle',
    texts(1),
    (list, args) => args.length > 0 && ofLink(list) && (args.length < 2 || args[1] === undefined || !!args[1]) && isHint(args[0]),
  );
  guardMethod(DOMTokenList.prototype, 'replace', texts(2), (list, args) => args.length > 1 && ofLink(list) && isHint(args[1]));
  guardSetter(DOMTokenList.prototype, 'value', text, (list, value) => ofLink(list) && isHint(value));

  // Windows of frames, objects and embeds would bring unguarded DOM functions.
  const withoutFrame = (name) => {
    const local = localName(name);
    return isFrame(local) ? `x-${local}` : name;
  };
  guardMethod(Document.prototype, 'createElement', (value, index) => (index === 0 ? withoutFrame(text(value)) : value), never);
  guardMethod(
    Document.prototype,
    'createElementNS',
    (value, index) => (index === 0 ? nullableText(value) : index === 1 ? withoutFrame(text(value)) : value),
    never,
  );
  guardMethod(
    DOMImplementation.prototype,
    'createDocument',
    (value, index) => (index === 0 ? nullableText(value) : index === 1 && value !== null ? withoutFrame(text(value)) : value),
    never,
  );
  // A customized built-in that extends a frame is created by its constructor, past createElement.
  const definitionOptions = (options) => {
    if (options === null || (typeof options !== 'object' && typeof options !== 'function')) return options;
    // Read once, like the native, prototype chain included.
    const extended = options.extends;
    return extended === undefined ? { __proto__: null } : { __proto__: null, extends: text(extended) };
  };
  guardMethod(
    CustomElementRegistry.prototype,
    'define',
    (value, index) => (index === 2 ? definitionOptions(value) : value),
    (registry, args) => {
      const options = args.length > 2 ? args[2] : undefined;
      return typeof options === 'object' && options !== null && options.extends !== undefined && isFrame(toLowerCase(options.extends));
    },
  );

  // A sanitizer configuration can keep link hints, and sanitizer input bypasses the policy.
  const sanitized = (value, index) => (index === 0 ? markup(value) : value);
  if (Element.prototype.setHTML) guardMethod(Element.prototype, 'setHTML', sanitized, never);
  if (ShadowRoot.prototype.setHTML) guardMethod(ShadowRoot.prototype, 'setHTML', sanitized, never);
  if (Document.parseHTML) guardMethod(Document, 'parseHTML', sanitized, never);

  // These bypass the policy or feed it fragments it cannot judge.
  guardMethod(Document.prototype, 'write', asIs, always);
  guardMethod(Document.prototype, 'writeln', asIs, always);
  guardMethod(Document.prototype, 'execCommand', texts(1), (document, args) => args.length > 0 && toLowerCase(args[0]) === 'inserthtml');
  delete window.XSLTProcessor;
})();
