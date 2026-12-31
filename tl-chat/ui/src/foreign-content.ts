/**
 * What keeps an answer from making the browser ask another server before anybody clicked.
 *
 * An answer is written by a model that reads mails, web pages and documents of other people. A
 * text among them can ask the model to write an address with data of the user in it. If the browser
 * loaded that address with the answer, the data would leave the application without a question.
 *
 * So an answer loads only pictures that are files of this application. Any other picture becomes a
 * link that names the server it leads to, and nothing else that loads by itself stays.
 * `HtmlSanitizer` does the same for text the server renders.
 */

/** The class of a link that stands in the place of a picture. */
export const PICTURE_LINK_CLASS = 'md-picture-link'

/** The class of the server name in such a link. */
export const PICTURE_HOST_CLASS = 'md-picture-host'

/**
 * Elements that load something, or restyle the page. What stands inside of them stays, e.g. the picture of
 * a `<picture>` and the text a `<video>` has for a browser that cannot show it.
 */
const LOADING_TAGS = ['style', 'picture', 'source', 'video', 'audio', 'track', 'image', 'feimage', 'mglyph']

/** Attributes whose address the browser loads by itself, whatever element they stand at. */
const LOADING_ATTRIBUTES = ['srcset', 'poster', 'background', 'sizes']

/** Configuration of `DOMPurify` in addition to its own defaults. */
export const NO_LOADING = { FORBID_TAGS: LOADING_TAGS, FORBID_ATTR: LOADING_ATTRIBUTES }

/** Pictures the browser reads from the address itself, without asking a server. */
const DATA_PICTURE = /^data:image\//i

/** The path of a picture file, or of the reference of a screenshot (`ScreenshotService#reference`). */
const PICTURE_PATH = /\.(?:png|jpe?g|gif|webp|avif|svg|ico|bmp)$|\/screenshot\/[\w-]+$/i

/** The CSS functions that load nothing. */
const HARMLESS_FUNCTIONS = new Set([
  'rgb', 'rgba', 'hsl', 'hsla', 'calc', 'min', 'max', 'clamp', 'var', 'translate', 'translatex', 'translatey', 'rotate',
  'scale', 'scalex', 'scaley', 'skewx', 'skewy', 'matrix',
])

/** A reference of a drawing to a part of itself, e.g. a gradient. */
const LOCAL_REFERENCE = /url\(\s*(['"]?)#[\w-]+\1\s*\)/gi

/** The attributes whose value is a text or an address that is followed only by a click. */
const TEXT_ATTRIBUTES = new Set(['alt', 'title', 'class', 'lang', 'dir', 'label', 'summary'])

/**
 * Whether the browser may load the picture with the answer.
 *
 * Decided by the address as the browser reads it, not by how it is written. A picture of the application is a
 * file without parameters: any other address of the application may answer with a redirect to another
 * server, or do something when it is asked.
 */
export function isOwnPicture(src: string): boolean {
  if (DATA_PICTURE.test(src.trim())) return true
  const url = parse(src)
  return url !== null && url.origin === window.location.origin && url.search === '' && !url.pathname.includes(';')
    && PICTURE_PATH.test(url.pathname)
}

/** Whether a style or an attribute of a drawing names nothing the browser would load. */
function isHarmlessStyle(value: string): boolean {
  const rest = value.replace(LOCAL_REFERENCE, '')
  // An escape or a comment could hide the name of a function.
  if (/[\\@]|\/\*/.test(rest)) return false
  return Array.from(rest.matchAll(/([\w-]*)\s*\(/g)).every((call) => HARMLESS_FUNCTIONS.has(call[1].toLowerCase()))
}

/**
 * Removes from a sanitized element what the browser would load by itself: a `DOMPurify`
 * `afterSanitizeAttributes` hook.
 *
 * To be called after the address of a screenshot was replaced by the one it is served under; `isServed`
 * tells such an address.
 */
export function loadNothing(node: Element, isServed: (src: string) => boolean) {
  const picture = node.nodeName === 'IMG'
  for (const { name, value } of Array.from(node.attributes)) {
    const attribute = name.toLowerCase()
    if (attribute === 'src') {
      if (!picture) node.removeAttribute(name)
    } else if (attribute === 'href' || attribute === 'xlink:href') {
      // A link is followed by a click; at any other element the browser loads the address.
      if (node.nodeName.toLowerCase() !== 'a' && !value.trim().startsWith('#')) node.removeAttribute(name)
    } else if (!TEXT_ATTRIBUTES.has(attribute) && !attribute.startsWith('aria-') && !attribute.startsWith('data-')) {
      if (!isHarmlessStyle(value)) node.removeAttribute(name)
    }
  }
  if (!picture) return
  const src = node.getAttribute('src')
  if (src !== null && !isServed(src) && !isOwnPicture(src)) node.replaceWith(pictureLink(node, src))
}

/** The link in the place of a picture: its alternative text and the server the address leads to. */
function pictureLink(image: Element, src: string): Node {
  const document = image.ownerDocument
  const text = image.getAttribute('alt')?.trim() ?? ''
  const url = parse(src)
  if (url === null || (url.protocol !== 'https:' && url.protocol !== 'http:') || image.closest('a') !== null) {
    // Nothing a click could open, or the link around the picture decides what a click opens.
    return document.createTextNode(text)
  }
  const link = document.createElement('a')
  link.className = PICTURE_LINK_CLASS
  link.setAttribute('href', url.href)
  if (text) link.append(text, ' ')
  const host = document.createElement('span')
  host.className = PICTURE_HOST_CLASS
  host.textContent = `(${url.host})`
  link.append(host)
  return link
}

/** The address as the browser reads it on this page, `null` for one it cannot read. */
function parse(address: string): URL | null {
  try {
    return new URL(address, document.baseURI)
  } catch {
    return null
  }
}
