/*
 * SPDX-FileCopyrightText: 2020 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.wysiwyg.ui;

import static com.top_logic.mig.html.HTMLConstants.*;

import java.io.IOException;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Attribute;
import org.jsoup.nodes.CDataNode;
import org.jsoup.nodes.Comment;
import org.jsoup.nodes.DataNode;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.Range;
import org.jsoup.nodes.TextNode;
import org.jsoup.parser.Parser;
import org.jsoup.select.Elements;

import com.top_logic.basic.Logger;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.annotation.FrameworkInternal;
import com.top_logic.basic.html.SafeHTML;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.knowledge.wrap.Wrapper;
import com.top_logic.layout.Flavor;
import com.top_logic.layout.basic.ThemeImage;
import com.top_logic.layout.form.model.utility.MaskedValues;
import com.top_logic.layout.provider.MetaResourceProvider;
import com.top_logic.mig.html.HTMLConstants;
import com.top_logic.mig.util.net.URLUtilities;
import com.top_logic.model.TLObject;
import com.top_logic.model.security.DiscoverRight;
import com.top_logic.tool.boundsec.CommandHandlerFactory;
import com.top_logic.tool.boundsec.ObjectNotFound;
import com.top_logic.tool.boundsec.commandhandlers.BookmarkFactory;
import com.top_logic.tool.boundsec.commandhandlers.BookmarkHandler;
import com.top_logic.tool.boundsec.commandhandlers.DefaultBookmarkHandler;
import com.top_logic.util.error.TopLogicException;

/**
 * Utilities for working with {@link TLObject} links.
 * 
 * @author <a href="mailto:dpa@top-logic.com">Diana Pankratz</a>
 */
public class TLObjectLinkUtil {


	/** Parameter to jump to a specific section in the source code of the {@link StructuredText}. */
	private static final String SECTION = "section";

	/** {@link TLObject} link attribute defining the section of a page to go to. */
	public static final String DATA_SECTION = "data-section";

	/** CSS class of TLObject links */
	public static final String TL_OBJECT = "tlObject";

	/** CSS class of the wrapper of TLObject links */
	public static final String TL_OBJECT_WRAPPER = "tlObjectWrapper";

	/**
	 * Attribute of the placeholder that stands for a masked object link, see
	 * {@link #maskLinks(String, Function)}. Its value is the token that names the hidden link, the
	 * empty string where nobody takes the link back.
	 */
	private static final String DATA_MASKED = "data-masked";

	/**
	 * Characters that can stand for the start of an element <code>a</code>: the characters
	 * themselves, a character reference of <code>&lt;</code>, or the character <code>&lt;</code>
	 * before a character reference, which can stand for the letter, see
	 * {@link #mayContainLink(String)}.
	 */
	private static final Pattern POSSIBLE_LINK = Pattern.compile("<[aA&]|&(?:lt|LT|#0*60|#[xX]0*3[cC])");

	/** The start of a start tag of an element <code>a</code>, up to the end of its name. */
	private static final Pattern START_TAG = Pattern.compile("<[aA](?=[\\s/>]|$)");

	/** The start of an end tag of an element <code>a</code>, up to the end of its name. */
	private static final Pattern END_TAG = Pattern.compile("</[aA](?=[\\s/>]|$)");

	/**
	 * Characters without which a text holds no class {@link #TL_OBJECT}: the word in any case, a
	 * numeric character reference, which can stand for a letter of it, or the characters that give
	 * the client <code>&amp;#</code> in escaped markup, see {@link #mayContainLink(String)}.
	 */
	private static final Pattern POSSIBLE_CLASS = Pattern.compile("(?i)tlobject|&#|&amp|&num;");

	/**
	 * The names of the block elements that the HTML check allows by default. Such an element ends
	 * the label of a hidden link whose start tag stands in characters, see
	 * {@link #maskLinkMarkup(Document, String, Predicate, Predicate)}. A block element that only an
	 * application allows, for example <code>section</code>, does not end the label.
	 */
	private static final Set<String> BLOCK_ELEMENTS = Set.of("address", "blockquote", "caption", "col", "colgroup",
		"dd", "div", "dl", "dt", "h1", "h2", "h3", "h4", "h5", "h6", "hr", "li", "ol", "p", "pre", "table", "tbody",
		"td", "tfoot", "th", "thead", "tr", "ul");

	/** Keeps the markup of each link to a discoverable object. */
	private static final Predicate<TLObject> ALL = object -> true;

	/**
	 * The target object of a TLObject link.
	 * 
	 * @param objectArgument
	 *        The parameters to determine the object.
	 * @return target object.
	 * 
	 * @throws ObjectNotFound
	 *         When informations the arguments should have lead to a valid object but it can not be
	 *         resolved, i.e. the informations are appropriate for some {@link BookmarkHandler} but
	 *         are invalid.
	 */
	public static Wrapper getObject(String objectArgument) throws ObjectNotFound {
		Map<String, Object> objectArguments = getObjectArgumentsMap(objectArgument);
		if (objectArguments == null) {
			return null;
		}
		DefaultBookmarkHandler handler = (DefaultBookmarkHandler) CommandHandlerFactory.getInstance().getHandler(
			DefaultBookmarkHandler.COMMAND_RESOLVE_BOOKMARK);
		return (Wrapper) handler.getBookmarkObject(objectArguments);
	}

	/**
	 * The object that the given link destination names, if the current user may discover it.
	 *
	 * <p>
	 * Serves the controls of the engine that display formatted text: they show an object link in
	 * place of a placeholder only if this method finds its object, see
	 * {@link #maskLinks(String, Function)}. A display that offers a link to follow can also ask
	 * whether a click can open the object, see {@link #unlinkUnopenable(Document, Predicate)}.
	 * </p>
	 *
	 * @param href
	 *        The destination of an object link, as {@link #getLinkDestination(TLObject, String)}
	 *        wrote it. May be <code>null</code>.
	 * @return The object, or <code>null</code> if the destination names no object that exists or
	 *         names an object that the current user may not discover. The two cases give the same
	 *         answer, so that the answer does not tell whether a hidden object exists.
	 */
	@FrameworkInternal
	public static Wrapper getDiscoverableObject(String href) {
		Wrapper target = linkedObject(href);
		return target == null || DiscoverRight.isMasked(target) ? null : target;
	}

	/**
	 * The object that the given link destination names, <code>null</code> if it names no object
	 * that exists.
	 */
	private static Wrapper linkedObject(String href) {
		if (href == null) {
			return null;
		}
		try {
			return getObject(href);
		} catch (ObjectNotFound | IndexOutOfBoundsException | IllegalArgumentException ex) {
			// The object does not exist, or the destination cannot be read.
			return null;
		} catch (RuntimeException ex) {
			// The link leads nowhere for the reader all the same, but the cause is not the link.
			Logger.debug("Cannot resolve the object link '" + href + "'.", ex, TLObjectLinkUtil.class);
			return null;
		}
	}

	/**
	 * The given HTML, in which each link to an object that the current user may not discover is
	 * replaced by a placeholder.
	 *
	 * <p>
	 * Applies the rule for a masked element to the object links of a formatted text: the
	 * placeholder <code>&lt;span data-masked="token"&gt;*****&lt;/span&gt;</code> has no label, no
	 * link and no identity of the object. A link whose destination names no existing object is
	 * masked as well, see {@link #getDiscoverableObject(String)}. A
	 * {@link #TL_OBJECT_WRAPPER wrapper} around the link, which holds the icon of the object's type,
	 * is replaced as a whole, the outermost one where there are several. All other content stays as
	 * it is.
	 * </p>
	 *
	 * <p>
	 * The rule holds for what the client receives, not only for the elements of the text: the
	 * markup of an object link can also stand in characters that the client gets as characters,
	 * for example in a text that the client shows (written with character references, or as a
	 * CDATA section that is written as text), in a comment, in the content of a script or a style,
	 * or in the value of an attribute. Such markup is masked in the characters, see
	 * {@link #maskLinksInText(String, Predicate)}.
	 * </p>
	 *
	 * <p>
	 * Serves the controls and outputs of the engine that send a stored formatted text to a client.
	 * An editor gives each masked link a token and takes the links back with
	 * {@link #restoreLinks(String, Function)} when the text comes back from the client, see
	 * {@link MaskedLinkTokens}. An output that does not come back, for example a preview, a label or
	 * an export, gives no tokens. Markup that is masked in characters gets no token, so saving the
	 * text deletes it.
	 * </p>
	 *
	 * @param html
	 *        The HTML source of a formatted text. May be <code>null</code>.
	 * @param tokens
	 *        Gives the token for each masked link element, in the order of the text, from the
	 *        markup that the placeholder replaces. <code>null</code> for placeholders without a
	 *        token.
	 * @return The masked HTML; the given HTML itself if it contains no link to mask.
	 */
	@FrameworkInternal
	public static String maskLinks(String html, Function<String, String> tokens) {
		return maskLinks(html, DiscoverRight::isDiscoverable, tokens);
	}

	/**
	 * The given HTML, in which each link to an object that the given reader may not see is replaced
	 * by a placeholder without a token, see {@link #maskLinks(String, Function)}.
	 *
	 * <p>
	 * Serves an output of the engine for a reader whose rights are not the Discover right of the
	 * current user, for example a language model that reads what the account of its run may read.
	 * </p>
	 *
	 * @param html
	 *        The HTML source of a formatted text. May be <code>null</code>.
	 * @param shown
	 *        Whether the reader may see a linked object. A link whose destination names no existing
	 *        object is masked without this check.
	 * @return The masked HTML; the given HTML itself if it contains no link to mask.
	 */
	@FrameworkInternal
	public static String maskLinksFor(String html, Predicate<? super TLObject> shown) {
		return maskLinks(html, shown, null);
	}

	private static String maskLinks(String html, Predicate<? super TLObject> shown, Function<String, String> tokens) {
		if (html == null || !mayContainLink(html)) {
			return html;
		}
		Document document = parseFragment(html);
		return maskLinks(document, html, shown, tokens) ? document.body().html() : html;
	}

	/**
	 * Whether the given HTML may contain an object link, as an element or as markup in characters.
	 *
	 * <p>
	 * The parser reads the name of an element only from the letters right after <code>&lt;</code>,
	 * never from a character reference, so an element needs <code>&lt;a</code> or
	 * <code>&lt;A</code>. Markup in characters is decoded twice: the parser decodes the source to
	 * the characters, and the client reads the characters as HTML once more. The characters need
	 * <code>&lt;a</code> as well: in a comment, a script or a style it stands as itself. In a text or
	 * an attribute value, <code>&lt;</code> can also be a character reference, and the letter can be
	 * a character reference after the character <code>&lt;</code>, which the parser then reads as
	 * text. The class of a link needs the word {@link #TL_OBJECT}, in any case, or a numeric
	 * character reference, which can stand for a letter of it. In escaped markup, the characters
	 * <code>&amp;#</code> of this reference can come from references as well: <code>&amp;</code>
	 * from a bare <code>&amp;</code>, from <code>&amp;amp</code> or from <code>&amp;#38;</code>,
	 * and <code>#</code> from a bare <code>#</code>, from <code>&amp;num;</code> or from
	 * <code>&amp;#35;</code>. So <code>&amp;amp;#79;</code> and <code>&amp;&amp;num;79;</code> in
	 * the text give the client <code>&amp;#79;</code>, which reads as a letter of the class. No
	 * named reference stands for a letter of the class. So a text without these is not parsed.
	 * </p>
	 */
	private static boolean mayContainLink(String html) {
		return POSSIBLE_LINK.matcher(html).find() && POSSIBLE_CLASS.matcher(html).find();
	}

	/**
	 * Replaces each link of the given document to an object that the current user may not discover
	 * by a placeholder, see {@link #maskLinks(String, Function)}.
	 *
	 * <p>
	 * For an output that works on the parsed text anyway, so that the text is parsed once. The
	 * document is parsed with tracked source positions, for example by
	 * {@link #parseTrackedFragment(String)}, so that the label of a link is masked also where it
	 * stands in the nodes after its start tag.
	 * </p>
	 *
	 * @param document
	 *        The parsed formatted text, changed in place.
	 * @param source
	 *        The text from which the document was parsed with tracked source positions, see
	 *        {@link Parser#setTrackPosition(boolean)}. It finds the end of a link whose start tag
	 *        stands in characters and whose label the parser put into the following nodes, see
	 *        {@link #maskLinksInText(String, Predicate)}.
	 * @param tokens
	 *        Gives the token for each masked link element, in the order of the text, from the
	 *        markup that the placeholder replaces, as the document writes it. <code>null</code> for
	 *        placeholders without a token.
	 * @return Whether a link was masked.
	 */
	@FrameworkInternal
	public static boolean maskLinks(Document document, String source, Function<String, String> tokens) {
		return maskLinks(document, source, DiscoverRight::isDiscoverable, tokens);
	}

	private static boolean maskLinks(Document document, String source, Predicate<? super TLObject> shown,
			Function<String, String> tokens) {
		boolean masked = maskLinkElements(document, shown, tokens);
		return maskLinkMarkup(document, source, shown, ALL) | masked;
	}

	private static boolean maskLinkElements(Document document, Predicate<? super TLObject> shown,
			Function<String, String> tokens) {
		boolean masked = false;
		for (Element link : document.select(ANCHOR + "." + TL_OBJECT)) {
			if (link.ownerDocument() != document) {
				// Inside a link or wrapper that is masked already.
				continue;
			}
			Wrapper target = linkedObject(link.attr(HREF_ATTR));
			if (target != null && shown.test(target)) {
				continue;
			}
			Element hidden = withWrapper(link);
			String token = tokens == null ? "" : tokens.apply(hidden.outerHtml());
			hidden.replaceWith(new Element(SPAN).attr(DATA_MASKED, token).text(MaskedValues.placeholder()));
			masked = true;
		}
		return masked;
	}

	/**
	 * The given object link with its {@link #TL_OBJECT_WRAPPER wrapper}, which holds the icon of
	 * the object's type: the outermost wrapper where there are several, also where the link stands
	 * in formatting within it, and the link itself where it has no wrapper.
	 */
	private static Element withWrapper(Element link) {
		Element result = link;
		for (Element ancestor : link.parents()) {
			if (isWrapper(ancestor)) {
				result = ancestor;
			}
		}
		return result;
	}

	/**
	 * Whether the given element is a {@link #TL_OBJECT_WRAPPER wrapper} of an object link.
	 */
	private static boolean isWrapper(Element element) {
		return element.is(SPAN + "." + TL_OBJECT_WRAPPER);
	}

	/**
	 * Removes the given object link and its {@link #TL_OBJECT_WRAPPER wrappers}, but not their
	 * content: the content of the link and the content of each wrapper stay in their place, except
	 * the icon of the object's type, see {@link #removeIcons(Element)}.
	 */
	private static void unwrapLink(Element link) {
		for (Element ancestor : link.parents()) {
			if (isWrapper(ancestor)) {
				removeIcons(ancestor);
				ancestor.unwrap();
			}
		}
		link.unwrap();
	}

	/**
	 * Removes the icon of the object's type from the given wrapper: each child element without
	 * text, link and placeholder, and a no-break space right after it.
	 */
	private static void removeIcons(Element wrapper) {
		for (Element child : new ArrayList<>(wrapper.children())) {
			if (child.hasText() || !child.select(ANCHOR + ", " + SPAN + "[" + DATA_MASKED + "]").isEmpty()) {
				continue;
			}
			if (child.nextSibling() instanceof TextNode space && NBSP.equals(space.getWholeText())) {
				space.remove();
			}
			child.remove();
		}
	}

	/**
	 * The given HTML for a display that offers object links to follow.
	 *
	 * <p>
	 * Each link to an object that the current user may not discover is masked without a token, see
	 * {@link #maskLinks(String, Function)}, and each link to an object that a click cannot open is
	 * replaced by its content, see {@link #unlinkUnopenable(Document, Predicate)}. Both hold also
	 * for the markup of a link in characters, see {@link #maskLinksInText(String, Predicate)}.
	 * </p>
	 *
	 * <p>
	 * Limit: the links that a click cannot open are replaced first, so the label after a divided
	 * start tag of a hidden link does not end at such a link. The classic display masks the
	 * characters before it calls this method.
	 * </p>
	 *
	 * @param html
	 *        The HTML source of a formatted text. May be <code>null</code>.
	 * @param linked
	 *        Whether a click on a link to the given discoverable object can open it.
	 * @return The HTML for the display; the given HTML itself if it contains no link to change.
	 */
	@FrameworkInternal
	public static String maskLinksForDisplay(String html, Predicate<? super TLObject> linked) {
		if (html == null || !mayContainLink(html)) {
			return html;
		}
		Document document = parseFragment(html);
		boolean masked = maskLinkElements(document, DiscoverRight::isDiscoverable, null);
		boolean unlinked = unlinkUnopenable(document, linked);
		boolean characters = maskLinkMarkup(document, html, DiscoverRight::isDiscoverable, linked);
		return masked || unlinked || characters ? document.body().html() : html;
	}

	/**
	 * Replaces each object link element of the given document to an object that the current user
	 * may discover, but that a click cannot open, by the content of the link.
	 *
	 * <p>
	 * A display offers a link only if a click can open its object. The decision belongs to the UI
	 * that runs the click, so the caller gives it. The label of the link stays as text: the user may
	 * see the label of a discoverable object. A link to an object that the user may not discover,
	 * or to no object, is not changed here: {@link #maskLinks(Document, String, Function)} masks
	 * it, and runs first. An editor keeps each link, so that saving the text keeps it.
	 * </p>
	 *
	 * @param document
	 *        The parsed formatted text, changed in place.
	 * @param linked
	 *        Whether a click on a link to the given discoverable object can open it.
	 * @return Whether a link was replaced.
	 */
	@FrameworkInternal
	public static boolean unlinkUnopenable(Document document, Predicate<? super TLObject> linked) {
		boolean unlinked = false;
		for (Element link : document.select(ANCHOR + "." + TL_OBJECT)) {
			Wrapper target = getDiscoverableObject(link.attr(HREF_ATTR));
			if (target != null && !linked.test(target)) {
				link.unwrap();
				unlinked = true;
			}
		}
		return unlinked;
	}

	/**
	 * The given characters, with the markup of each object link in them masked.
	 *
	 * <p>
	 * Serves each output that gives a client markup as characters: the client then shows, or
	 * keeps, the label and the identity of a linked object as characters. The characters are
	 * searched for each start tag of an element <code>a</code>, wherever it stands, also where a
	 * parser would read no element, for example in a comment or in the content of a script. A
	 * start tag with the class {@link #TL_OBJECT} is the start of an object link, which ends after
	 * the next end tag <code>&lt;/a&gt;</code>, or at the end of the characters. A link to an object
	 * that the current user may not discover, or to no object, is replaced by the placeholder, with
	 * its outermost {@link #TL_OBJECT_WRAPPER wrapper} and the icon of its type in it. The tags of a
	 * link to an object that the given test refuses are removed, so that its label stays without the
	 * identity of the object. All other characters stay as they are.
	 * </p>
	 *
	 * <p>
	 * The masking depends on what the client receives, not on the form of the stored text: the
	 * markup of a link in a CDATA section, which the classic UI writes as text, and the same markup
	 * written with character references give the client the same characters, and are masked in
	 * the same way.
	 * </p>
	 *
	 * <p>
	 * The characters must be written as text, with each <code>&lt;</code> escaped, for example as
	 * plain text: a change of characters that a browser reads as markup can change the elements
	 * that it builds. In a parsed text, the character data whose characters the browser reads as
	 * markup, a comment or the content of a script, a style or another raw text element, is
	 * replaced as a whole by the placeholder, see {@link #maskLinks(String, Function)}.
	 * </p>
	 *
	 * @param characters
	 *        The characters that a client gets. May be <code>null</code>.
	 * @param linked
	 *        Whether the markup of a link to the given discoverable object may stay.
	 * @return The masked characters; the given characters themselves if they contain no link to
	 *         change.
	 */
	@FrameworkInternal
	public static String maskLinksInText(String characters, Predicate<? super TLObject> linked) {
		if (characters == null) {
			return null;
		}
		return new CharacterMasking(DiscoverRight::isDiscoverable, linked).mask(characters);
	}

	/**
	 * Masks the markup of object links in each character data of the given document: the text,
	 * a CDATA section, the content of a comment, a script and a style, and the value of each
	 * attribute.
	 *
	 * <p>
	 * The output escapes a text and an attribute value, so only the characters of the link change
	 * there. The browser reads the characters of other character data as markup: a comment ends at
	 * <code>--&gt;</code>, a script at <code>&lt;/script</code>, and both can depend on the
	 * characters before. A change of a part could end such character data at another place and
	 * build an element that no check has seen. So such character data is replaced as a whole by the
	 * placeholder when it holds the markup of a link to change, also of a link whose label could
	 * stay.
	 * </p>
	 *
	 * <p>
	 * A link whose start tag stands in characters and that has no end tag there can have its label
	 * in the following nodes, for example where the HTML parser reads a CDATA section as a comment
	 * up to the first <code>&gt;</code>. With the source of the document, the character data of the
	 * following nodes up to the next end tag <code>&lt;/a</code> in the source, or to the end of the
	 * source where no end tag follows, is masked as well, and so is each attribute value that is not
	 * empty of an element in this range. The label ends at the end of the element that holds the
	 * start tag, at the next link or its wrapper, as the browser ends a link where the next one
	 * starts, and at the start of the next block element, for example a paragraph. So a start tag
	 * without its end tag does not clear the text of the next paragraph or the label of another
	 * link, also where the start tag stands between two paragraphs. A further start tag of a hidden
	 * link without its end tag in a label starts its own label.
	 * </p>
	 *
	 * @see #maskLinksInText(String, Predicate)
	 */
	private static boolean maskLinkMarkup(Document document, String source, Predicate<? super TLObject> shown,
			Predicate<? super TLObject> linked) {
		CharacterMasking masking = new CharacterMasking(shown, linked);
		boolean changed = false;
		// The parent of the node with the start tag of a hidden link whose label follows in the
		// document; null if there is none.
		Node labelScope = null;
		// The source position before which the nodes in the label scope are the label.
		int labelEnd = 0;
		for (Node node : document.nodeStream().toList()) {
			if (labelScope != null && !inLabel(node, labelScope, labelEnd)) {
				labelScope = null;
			}
			if (node instanceof Element element) {
				for (Attribute attribute : element.attributes()) {
					String value = attribute.getValue();
					// In the label, a value can show the label, for example as the alternative text
					// of an image. The placeholder is no type of a script that a browser runs, and
					// no URL with a scheme.
					String masked = labelScope != null && !value.isEmpty() ? MaskedValues.placeholder()
						: masking.mask(value);
					if (!masked.equals(value)) {
						attribute.setValue(masked);
						changed = true;
					}
				}
				continue;
			}
			String data = characterData(node);
			if (data == null) {
				continue;
			}
			String masked = masking.mask(data);
			Range range = node.sourceRange();
			boolean labelOpen = labelScope != null;
			if (masking.hidesOpenLink() && range.isTracked()) {
				if (!labelOpen) {
					labelScope = node.parentNode();
				}
				// A further start tag in a label starts its own label. It keeps the scope of the
				// former label, which holds the node and can be wider than its parent.
				int endTag = endTagAfter(source, range.endPos());
				// Without an end tag, the label can reach to the end of the source.
				labelEnd = endTag < 0 ? source.length() : endTag;
			}
			if (labelOpen) {
				// The label of a hidden link whose start tag stands in a former node.
				setCharacterData(node, isRaw(node) ? MaskedValues.placeholder() : "");
				changed = true;
			} else if (!masked.equals(data)) {
				setCharacterData(node, isRaw(node) ? MaskedValues.placeholder() : masked);
				changed = true;
			}
		}
		return changed;
	}

	/**
	 * Whether the given node, which follows the start tag of a hidden link in the document, belongs
	 * to its label: it stands in the given scope, before the given source position, and no other
	 * link, no wrapper of a link and no block element starts before it.
	 */
	private static boolean inLabel(Node node, Node scope, int end) {
		if (node instanceof Element element && (element.normalName().equals(ANCHOR) || element.hasAttr(DATA_MASKED)
			|| element.is(SPAN + "." + TL_OBJECT_WRAPPER))) {
			// The browser ends a link where the next one starts. A placeholder stands for a link,
			// and the wrapper of a link with the icon of its type belongs to the link.
			return false;
		}
		if (node instanceof Element element && BLOCK_ELEMENTS.contains(element.normalName())) {
			// A start tag outside a paragraph must not clear the paragraphs after it.
			return false;
		}
		Range range = node.sourceRange();
		if (range.isTracked() && range.startPos() >= end) {
			return false;
		}
		for (Node parent = node.parentNode(); parent != null; parent = parent.parentNode()) {
			if (parent == scope) {
				return true;
			}
		}
		return false;
	}

	/**
	 * The characters of the given node, if it is character data; <code>null</code> otherwise.
	 */
	private static String characterData(Node node) {
		if (node instanceof TextNode text) {
			// A CDATA section is a text node as well.
			return text.getWholeText();
		}
		if (node instanceof DataNode data) {
			return data.getWholeData();
		}
		if (node instanceof Comment comment) {
			return comment.getData();
		}
		return null;
	}

	private static void setCharacterData(Node node, String data) {
		if (node instanceof TextNode text) {
			text.text(data);
		} else if (node instanceof DataNode dataNode) {
			dataNode.setWholeData(data);
		} else {
			((Comment) node).setData(data);
		}
	}

	/**
	 * Whether the browser can read the characters of the given character data as markup, so that
	 * they must not change in part.
	 */
	private static boolean isRaw(Node node) {
		if (node instanceof CDataNode || node instanceof DataNode || node instanceof Comment) {
			return true;
		}
		Node parent = node.parentNode();
		return parent instanceof Element element && SafeHTML.RAW_TEXT_ELEMENTS.contains(element.normalName());
	}

	/**
	 * The position of the first end tag of an element <code>a</code> in the given source at or after
	 * the given position; -1 if there is none.
	 */
	private static int endTagAfter(String source, int from) {
		Matcher end = END_TAG.matcher(source);
		return end.find(from) ? end.start() : -1;
	}

	/**
	 * Masks the markup of object links in characters, see {@link #maskLinksInText(String, Predicate)}.
	 */
	private static final class CharacterMasking {

		private final Predicate<? super TLObject> _shown;

		private final Predicate<? super TLObject> _linked;

		private boolean _hidesOpenLink;

		CharacterMasking(Predicate<? super TLObject> shown, Predicate<? super TLObject> linked) {
			_shown = shown;
			_linked = linked;
		}

		/**
		 * Whether the last {@link #mask(String)} masked a hidden link without an end tag in the
		 * characters, whose label can follow them.
		 */
		boolean hidesOpenLink() {
			return _hidesOpenLink;
		}

		String mask(String characters) {
			_hidesOpenLink = false;
			if (characters.indexOf('<') < 0 || !POSSIBLE_CLASS.matcher(characters).find()) {
				return characters;
			}
			List<int[]> wrappers = wrappers(characters);
			Matcher start = START_TAG.matcher(characters);
			StringBuilder result = null;
			int copied = 0;
			int next = 0;
			while (next < characters.length() && start.find(next)) {
				int linkStart = start.start();
				int tagEnd = endOfTag(characters, start.end());
				Element tag = parseStartTag(characters.substring(linkStart, tagEnd));
				if (tag == null || !tag.hasClass(TL_OBJECT)) {
					next = start.end();
					continue;
				}
				Matcher end = END_TAG.matcher(characters);
				boolean closed = end.find(tagEnd);
				int contentEnd = closed ? end.start() : characters.length();
				int linkEnd = closed ? endOfTag(characters, end.end()) : characters.length();

				Wrapper target = linkedObject(tag.attr(HREF_ATTR));
				int replaceStart = linkStart;
				String replacement;
				if (target == null || !_shown.test(target)) {
					for (int[] wrapper : wrappers) {
						if (wrapper[0] < linkStart && linkStart < wrapper[1] && wrapper[0] >= copied) {
							replaceStart = Math.min(replaceStart, wrapper[0]);
							linkEnd = Math.max(linkEnd, wrapper[1]);
						}
					}
					replacement = MaskedValues.placeholder();
					_hidesOpenLink |= !closed;
				} else if (!_linked.test(target)) {
					// The label can hold the markup of another link.
					replacement = new CharacterMasking(_shown, _linked).mask(characters.substring(tagEnd, contentEnd));
				} else {
					next = tagEnd;
					continue;
				}
				if (result == null) {
					result = new StringBuilder(characters.length());
				}
				result.append(characters, copied, replaceStart).append(replacement);
				copied = linkEnd;
				next = linkEnd;
			}
			if (result == null) {
				return characters;
			}
			return result.append(characters, copied, characters.length()).toString();
		}

		/**
		 * The ranges <code>[start, end)</code> of the outermost {@link #TL_OBJECT_WRAPPER
		 * wrappers} in the given characters, read with the HTML parser.
		 */
		private static List<int[]> wrappers(String characters) {
			if (!characters.toLowerCase(Locale.ROOT).contains(TL_OBJECT_WRAPPER.toLowerCase(Locale.ROOT))) {
				return List.of();
			}
			List<int[]> result = new ArrayList<>();
			Element body = parseTrackedFragment(characters).body();
			for (Element wrapper : body.select(SPAN + "." + TL_OBJECT_WRAPPER)) {
				if (wrapper.parents().stream().anyMatch(ancestor -> ancestor.is(SPAN + "." + TL_OBJECT_WRAPPER))) {
					continue;
				}
				Range start = wrapper.sourceRange();
				if (!start.isTracked()) {
					continue;
				}
				Range end = wrapper.endSourceRange();
				int endPos = end.isTracked() && !end.isImplicit() ? end.endPos() : characters.length();
				result.add(new int[] { start.startPos(), endPos });
			}
			return result;
		}
	}

	/**
	 * The position after the end of the tag whose name ends at the given position: after the next
	 * <code>&gt;</code> that stands in no quoted attribute value, or the end of the characters.
	 */
	private static int endOfTag(String characters, int afterName) {
		char quote = 0;
		boolean value = false;
		for (int index = afterName, length = characters.length(); index < length; index++) {
			char c = characters.charAt(index);
			if (quote != 0) {
				if (c == quote) {
					quote = 0;
					value = false;
				}
			} else if (c == '>') {
				return index + 1;
			} else if (c == '=') {
				value = true;
			} else if (value && (c == '"' || c == '\'')) {
				quote = c;
			} else if (!Character.isWhitespace(c)) {
				// A name, or an attribute value without quotes.
				value = false;
			}
		}
		return characters.length();
	}

	/**
	 * The element of the given start tag of an element <code>a</code>, with its attributes as the
	 * parser reads them; <code>null</code> if the parser reads no such element.
	 */
	private static Element parseStartTag(String tag) {
		String complete = tag.endsWith(">") ? tag : tag + ">";
		Element body = Jsoup.parseBodyFragment(complete).body();
		Element first = body.childrenSize() == 0 ? null : body.child(0);
		return first != null && first.normalName().equals(ANCHOR) ? first : null;
	}

	/**
	 * The given HTML with each placeholder of {@link #maskLinks(String, Function)} replaced by the
	 * object link that its token names.
	 *
	 * <p>
	 * Serves the editors of the engine: the links that the client received masked come back where
	 * the client keeps their placeholders. A link whose placeholder the user deleted is deleted. A
	 * placeholder whose token names no link is dropped, so that a client cannot bring in a link that
	 * it did not receive.
	 * </p>
	 *
	 * @param html
	 *        The HTML of a formatted text as the client sent it. May be <code>null</code>.
	 * @param links
	 *        Gives the markup of the link that a token names, <code>null</code> for a token that
	 *        names no link.
	 * @return The HTML with the links; the given HTML itself if it contains no placeholder.
	 */
	@FrameworkInternal
	public static String restoreLinks(String html, Function<String, String> links) {
		if (html == null || !html.contains(DATA_MASKED)) {
			return html;
		}
		Document document = parseFragment(html);
		return restoreLinks(document, links) ? document.body().html() : html;
	}

	/**
	 * Replaces each placeholder of {@link #maskLinks(String, Function)} in the given document by
	 * the object link that its token names, see {@link #restoreLinks(String, Function)}.
	 *
	 * <p>
	 * For an editor that works on the parsed text anyway, so that the text is not written and
	 * parsed again in another syntax: the link is parsed with the parser of the given document.
	 * </p>
	 *
	 * @param document
	 *        The parsed text of the client, changed in place.
	 * @param links
	 *        Gives the markup of the link that a token names, <code>null</code> for a token that
	 *        names no link.
	 * @return Whether the document contained a placeholder.
	 */
	@FrameworkInternal
	public static boolean restoreLinks(Document document, Function<String, String> links) {
		Elements placeholders = document.select(SPAN + "[" + DATA_MASKED + "]");
		for (Element placeholder : placeholders) {
			String link = links.apply(placeholder.attr(DATA_MASKED));
			if (link != null) {
				placeholder.before(link);
			}
			placeholder.remove();
		}
		return !placeholders.isEmpty();
	}

	/**
	 * The given HTML of a client with each object link checked as a link that a save brings into
	 * a text.
	 *
	 * <p>
	 * Applies the rule of the mention list to each object link that a client sends: the current
	 * user must be allowed to discover its object, see {@link #getDiscoverableObject(String)}. A
	 * link to an object that the user may not discover, or to no object, is removed together with
	 * the icon of the object's type in its {@link #TL_OBJECT_WRAPPER wrapper}. The content of the
	 * link, its label, and the other content of the wrapper stay in their place and are checked as
	 * well: a link in it is checked, and a placeholder in it is taken back. A link that stays gets
	 * the destination that {@link #getLinkDestination(TLObject, String)} writes for its object, so
	 * that it holds no host or query of the client. Its label stays as the client wrote it.
	 * </p>
	 *
	 * <p>
	 * Serves the editors of the engine when they save a text of the client. An editor sends a link
	 * to an object that the user may not discover only as a placeholder, see
	 * {@link #maskLinks(String, Function)}. So the editor checks the text before it puts back the
	 * links of the placeholders with {@link #restoreLinks(String, Function)}, and the link of a
	 * placeholder is not checked. It comes from the stored text, or from markup that a command of
	 * the application inserted at the cursor ({@link MaskedLinkTokens#maskInserted(String)}). Such
	 * markup is made by the application on the server, which is responsible for its links. The
	 * stored text gives no other exemption: a link that the client sends as a link is checked also
	 * where the stored text holds it, so that a save does not tell which link a placeholder stands
	 * for.
	 * </p>
	 *
	 * @param html
	 *        The HTML of a formatted text as the client sent it. May be <code>null</code>.
	 * @return The checked HTML; the given HTML itself if no link changed.
	 */
	@FrameworkInternal
	public static String checkClientLinks(String html) {
		if (html == null || !mayContainLink(html)) {
			return html;
		}
		Document document = parseFragment(html);
		return checkClientLinks(document) ? document.body().html() : html;
	}

	/**
	 * Checks each object link of the given parsed text of a client, see
	 * {@link #checkClientLinks(String)}.
	 *
	 * <p>
	 * For an editor that works on the parsed text anyway, so that the text is not written and
	 * parsed again in another syntax.
	 * </p>
	 *
	 * @param document
	 *        The parsed text of the client, changed in place.
	 * @return Whether a link changed.
	 */
	@FrameworkInternal
	public static boolean checkClientLinks(Document document) {
		boolean changed = false;
		for (Element link : document.select(ANCHOR + "." + TL_OBJECT)) {
			Wrapper target = getDiscoverableObject(link.attr(HREF_ATTR));
			if (target == null) {
				unwrapLink(link);
				changed = true;
				continue;
			}
			String destination = getLinkDestination(target, null);
			if (!destination.equals(link.attr(HREF_ATTR))) {
				link.attr(HREF_ATTR, destination);
				changed = true;
			}
		}
		return changed;
	}

	private static Document parseFragment(String html) {
		Document document = parseTrackedFragment(html);
		document.outputSettings().prettyPrint(false);
		return document;
	}

	/**
	 * The given HTML, parsed as the content of a body, as {@link Jsoup#parseBodyFragment(String)}
	 * does, with the source position of each node, see {@link Parser#setTrackPosition(boolean)}.
	 *
	 * <p>
	 * For an output that masks the parsed text with {@link #maskLinks(Document, String, Function)}.
	 * </p>
	 */
	@FrameworkInternal
	public static Document parseTrackedFragment(String html) {
		Document document = Document.createShell("");
		Element body = document.body();
		List<Node> nodes = Parser.htmlParser().setTrackPosition(true).parseFragmentInput(html, body, "");
		for (Node node : nodes.toArray(new Node[0])) {
			body.appendChild(node);
		}
		return document;
	}

	/**
	 * A map of all key value pairs of the given String.
	 * 
	 * <p>
	 * The pairs are separated by "&" and keys and values are separated by "=".
	 * </p>
	 * 
	 * @param objectArgument
	 *        String containing the key value pairs.
	 * @return Converted key value pairs as {@link Map}.
	 */
	public static Map<String, Object> getObjectArgumentsMap(String objectArgument) {
		int index = objectArgument.lastIndexOf("?");
		if (index == -1) {
			return null;
		}
		String parameters = objectArgument.substring(index + 1);
		Map<String, Object> result = new HashMap<>();
		for (String keyValue : StringServices.split(parameters, '&')) {
			int valueSeparator = keyValue.indexOf('=');
			String key = keyValue.substring(0, valueSeparator);
			String value = keyValue.substring(valueSeparator + 1);
			result.put(URLUtilities.urlDecode(key), URLUtilities.urlDecode(value));
		}
		return result;
	}

	/**
	 * Creates a {@link TLObject} link HTML snippet.
	 * @param object
	 *        The {@link TLObject} to which the link leads.
	 * @param linkText
	 *        The text representing the link.
	 * @param goTo
	 *        Goto id inside of the {@link TLObject} source code.
	 * 
	 * @return {@link String} with HTML Snippet of the link.
	 */
	public static String getLink(TLObject object, String linkText, String goTo) {
		String pageName = MetaResourceProvider.INSTANCE.getLabel(object);
		if (linkText == null) {
			linkText = pageName;
		}
		final ThemeImage image = MetaResourceProvider.INSTANCE.getImage(object, Flavor.DEFAULT);
		StringWriter stringWriter = new StringWriter();

		writeLink(stringWriter, object, goTo, image, linkText);

		return stringWriter.toString();
	}

	/**
	 * Writes the link to a {@link TLObject}
	 * 
	 * @param stringWriter
	 *        {@link StringWriter} to write the link to
	 * @param targetObject
	 *        Target object of the link.
	 * @param section
	 *        Goto id inside of the {@link TLObject} source code.
	 * @param image
	 *        Icon of the {@link TLObject}
	 * @param linkText
	 *        The text representing the link.
	 */
	private static void writeLink(StringWriter stringWriter, TLObject targetObject,
			String section, final ThemeImage image, String linkText) {
		try (TagWriter writer = new TagWriter(stringWriter)) {
			writer.beginBeginTag(ANCHOR);
			writer.writeAttribute(HREF_ATTR, getLinkDestination(targetObject, section));
			writeGotoSection(writer, section);
			writer.beginCssClasses();
			writer.append(TL_OBJECT);
			writer.endCssClasses();
			writer.endBeginTag();
			writer.writeText(linkText);
			writer.endTag(ANCHOR);
		} catch (IOException exception) {
			throw new TopLogicException(I18NConstants.WRITE_LINK_ERROR, exception);
		}
	}


	/**
	 * Creates the {@link HTMLConstants#HREF_ATTR} attribute containing information about the target
	 * object.
	 * 
	 * @param targetObject
	 *        The destination of the link.
	 * @param section
	 *        The parameter containing the section to jump to in the source code. If
	 *        <code>null</code> the parameter will not be added to the attribute href.
	 */
	public static String getLinkDestination(TLObject targetObject, String section) {
		StringBuilder urlBuilder = new StringBuilder();
		BookmarkFactory.appendURLEncodedBookmarkArguments(urlBuilder, targetObject, null);
		URLUtilities.appendUrlArg(urlBuilder, false, SECTION, section);
		return urlBuilder.toString();
	}

	/**
	 * Write a {@link #DATA_SECTION} attribute.
	 * 
	 * @param section
	 *        The section of the page to go to.
	 * @throws IOException
	 *         If writing to the underlying writer fails.
	 */
	private static void writeGotoSection(TagWriter writer, String section) throws IOException {
		if (section != null) {
			writer.beginAttribute(DATA_SECTION);
			writer.writeAttributeText(section);
			writer.endAttribute();
		}
	}

}
