/*
 * SPDX-FileCopyrightText: 2020 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.wysiwyg.ui;

import static com.top_logic.mig.html.HTMLConstants.*;

import java.io.IOException;
import java.io.StringWriter;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Range;
import org.jsoup.parser.Parser;
import org.jsoup.select.Elements;

import com.top_logic.basic.Logger;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.annotation.FrameworkInternal;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.knowledge.gui.AbstractTLItemResourceProvider;
import com.top_logic.knowledge.wrap.Wrapper;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.Flavor;
import com.top_logic.layout.basic.ThemeImage;
import com.top_logic.layout.form.model.utility.MaskedValues;
import com.top_logic.layout.provider.MetaResourceProvider;
import com.top_logic.mig.html.HTMLConstants;
import com.top_logic.mig.html.layout.LayoutComponent;
import com.top_logic.mig.util.net.URLUtilities;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLType;
import com.top_logic.model.security.DiscoverRight;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.CommandHandlerFactory;
import com.top_logic.tool.boundsec.ObjectNotFound;
import com.top_logic.tool.boundsec.commandhandlers.BookmarkFactory;
import com.top_logic.tool.boundsec.commandhandlers.BookmarkHandler;
import com.top_logic.tool.boundsec.commandhandlers.DefaultBookmarkHandler;
import com.top_logic.tool.boundsec.commandhandlers.GotoHandler;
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
	 * {@link #maskLinks(String, Function)}. The classic UI offers a link to follow only if a click
	 * can open its object, see {@link #canOpen(TLObject, LayoutComponent)}.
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
	 * Whether a click on a link to the given object, in the given component, can open the object
	 * for the current user.
	 *
	 * <p>
	 * This is the goto check of the view that would show the object: the goto target of the given
	 * component for the type of the object, or else the views that are default for the type, see
	 * {@link GotoHandler#canShow(Object, LayoutComponent)}. The goto of a click selects its view
	 * in the same way, and a reference field of the classic UI shows a value as a link by the same
	 * check, see {@link AbstractTLItemResourceProvider#getLink(DisplayContext, Object)}.
	 * </p>
	 *
	 * <p>
	 * The check can refuse an object that the user may read: a view can have access rights of its
	 * own, and a type can have no view at all. A link that a click cannot open makes no sense, so
	 * the display of the classic UI offers no such link, see
	 * {@link #unlinkUnopenable(Document, LayoutComponent)}.
	 * </p>
	 *
	 * @param object
	 *        The object of a link.
	 * @param departure
	 *        The component that shows the link. <code>null</code> if there is none.
	 * @return Whether the goto check allows to show the object.
	 */
	@FrameworkInternal
	public static boolean canOpen(TLObject object, LayoutComponent departure) {
		return GotoHandler.canShow(object, gotoTarget(object, departure));
	}

	/**
	 * The view that the given component names as goto target for the given object,
	 * <code>null</code> for the views that are default for its type.
	 */
	private static LayoutComponent gotoTarget(TLObject object, LayoutComponent departure) {
		if (departure == null) {
			return null;
		}
		Map<TLType, LayoutComponent> targets = departure.getGotoTargets();
		if (targets == null) {
			// The component is not resolved yet, so it names no goto target.
			return null;
		}
		return TLModelUtil.getBestMatch(object, targets);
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
	 * Serves the controls and outputs of the engine that send a stored formatted text to a client.
	 * An editor gives each masked link a token and takes the links back with
	 * {@link #restoreLinks(String, Function)} when the text comes back from the client, see
	 * {@link MaskedLinkTokens}. An output
	 * that does not come back, for example a preview, a label or an export, gives no tokens.
	 * </p>
	 *
	 * @param html
	 *        The HTML source of a formatted text. May be <code>null</code>.
	 * @param tokens
	 *        Gives the token for each masked link, in the order of the text, from the markup that
	 *        the placeholder replaces. <code>null</code> for placeholders without a token.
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
		return maskLinks(document, shown, tokens) ? document.body().html() : html;
	}

	/**
	 * Whether the given HTML may contain an element <code>a</code>.
	 *
	 * <p>
	 * The parser reads the name of an element only from the letters right after <code>&lt;</code>,
	 * never from a character reference, so a text without <code>&lt;a</code> and
	 * <code>&lt;A</code> holds no link. The class of a link is not checked here: the text can give
	 * it in each form that the parser accepts, for example with a character reference, so it is
	 * checked in the parsed text only.
	 * </p>
	 */
	private static boolean mayContainLink(String html) {
		return html.contains("<a") || html.contains("<A");
	}

	/**
	 * Replaces each link of the given document to an object that the current user may not discover
	 * by a placeholder, see {@link #maskLinks(String, Function)}.
	 *
	 * <p>
	 * For an output that works on the parsed text anyway, so that the text is parsed once.
	 * </p>
	 *
	 * @param document
	 *        The parsed formatted text, changed in place.
	 * @param tokens
	 *        Gives the token for each masked link, in the order of the text, from the markup that
	 *        the placeholder replaces, as the document writes it. <code>null</code> for
	 *        placeholders without a token.
	 * @return Whether a link was masked.
	 */
	@FrameworkInternal
	public static boolean maskLinks(Document document, Function<String, String> tokens) {
		return maskLinks(document, DiscoverRight::isDiscoverable, tokens);
	}

	private static boolean maskLinks(Document document, Predicate<? super TLObject> shown,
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
			Element hidden = link;
			for (Element ancestor : link.parents()) {
				// The outermost wrapper, also where the link stands in formatting within it.
				if (ancestor.is(SPAN + "." + TL_OBJECT_WRAPPER)) {
					hidden = ancestor;
				}
			}
			String token = tokens == null ? "" : tokens.apply(hidden.outerHtml());
			hidden.replaceWith(new Element(SPAN).attr(DATA_MASKED, token).text(MaskedValues.placeholder()));
			masked = true;
		}
		return masked;
	}

	/**
	 * The given HTML for a display that offers object links to follow.
	 *
	 * <p>
	 * Each link to an object that the current user may not discover is masked without a token, see
	 * {@link #maskLinks(String, Function)}, and each link to an object that a click cannot open is
	 * replaced by its content, see {@link #unlinkUnopenable(Document, LayoutComponent)}.
	 * </p>
	 *
	 * @param html
	 *        The HTML source of a formatted text. May be <code>null</code>.
	 * @param departure
	 *        The component that shows the text. <code>null</code> if there is none.
	 * @return The HTML for the display; the given HTML itself if it contains no link to change.
	 */
	@FrameworkInternal
	public static String maskLinksForDisplay(String html, LayoutComponent departure) {
		if (html == null || !mayContainLink(html)) {
			return html;
		}
		Document document = parseFragment(html);
		boolean masked = maskLinks(document, DiscoverRight::isDiscoverable, null);
		boolean unlinked = unlinkUnopenable(document, departure);
		return masked || unlinked ? document.body().html() : html;
	}

	/**
	 * Replaces each object link of the given document to an object that the current user may
	 * discover, but that a click cannot open, by the content of the link.
	 *
	 * <p>
	 * A display offers a link only if a click can open its object, see
	 * {@link #canOpen(TLObject, LayoutComponent)}. The label of the link stays as text: the user
	 * may see the label of a discoverable object. A link to an object that the user may not
	 * discover, or to no object, is not changed here: {@link #maskLinks(Document, Function)} masks
	 * it, and runs first. An editor keeps each link, so that saving the text keeps it.
	 * </p>
	 *
	 * @param document
	 *        The parsed formatted text, changed in place.
	 * @param departure
	 *        The component that shows the text. <code>null</code> if there is none.
	 * @return Whether a link was replaced.
	 */
	@FrameworkInternal
	public static boolean unlinkUnopenable(Document document, LayoutComponent departure) {
		boolean unlinked = false;
		for (Element link : document.select(ANCHOR + "." + TL_OBJECT)) {
			Wrapper target = getDiscoverableObject(link.attr(HREF_ATTR));
			if (target != null && !canOpen(target, departure)) {
				link.unwrap();
				unlinked = true;
			}
		}
		return unlinked;
	}

	/**
	 * The given text, which a client shows as characters, with each object link in it masked.
	 *
	 * <p>
	 * Serves an output that writes markup as text, for example the content of a CDATA section of a
	 * stored formatted text, which the classic UI writes as text. Read as HTML, the text can hold
	 * object links, and the reader sees the label and the identity of each of them as
	 * characters. Each object link that the HTML parser finds in the text is changed in the
	 * characters: a link to an object that the current user may not discover, or to no object, is
	 * replaced by the placeholder, with its outermost {@link #TL_OBJECT_WRAPPER wrapper}, as
	 * {@link #maskLinks(String, Function)} does. The tags of a link to an object that the given
	 * test refuses are removed, so that its content stays without the identity of the object. All
	 * other characters stay as they are.
	 * </p>
	 *
	 * @param text
	 *        The characters to show. May be <code>null</code>.
	 * @param linked
	 *        Whether the markup of a link to the given discoverable object may stay.
	 * @return The masked text; the given text itself if it contains no link to change.
	 */
	@FrameworkInternal
	public static String maskLinksInText(String text, Predicate<? super TLObject> linked) {
		if (text == null || !mayContainLink(text)) {
			return text;
		}
		Document document = Parser.htmlParser().setTrackPosition(true).parseInput(text, "");
		StringBuilder result = new StringBuilder();
		int copied = 0;
		boolean changed = false;
		for (Element link : document.select(ANCHOR + "." + TL_OBJECT)) {
			Range start = link.sourceRange();
			if (!start.isTracked() || start.startPos() < copied) {
				// Inside markup that is replaced already.
				continue;
			}
			Wrapper target = linkedObject(link.attr(HREF_ATTR));
			if (target == null || !DiscoverRight.isDiscoverable(target)) {
				Element hidden = link;
				for (Element ancestor : link.parents()) {
					if (ancestor.is(SPAN + "." + TL_OBJECT_WRAPPER) && ancestor.sourceRange().isTracked()) {
						hidden = ancestor;
					}
				}
				result.append(text, copied, Math.max(copied, hidden.sourceRange().startPos()));
				result.append(MaskedValues.placeholder());
				copied = endOfMarkup(hidden, text);
				changed = true;
			} else if (!linked.test(target)) {
				result.append(text, copied, start.startPos());
				copied = start.endPos();
				Range end = link.endSourceRange();
				if (end.isTracked() && !end.isImplicit()) {
					result.append(text, copied, end.startPos());
					copied = end.endPos();
				}
				changed = true;
			}
		}
		if (!changed) {
			return text;
		}
		return result.append(text, copied, text.length()).toString();
	}

	/**
	 * The position in the given text after the end tag of the given element; the end of the text,
	 * if the element has no end tag in the text.
	 */
	private static int endOfMarkup(Element element, String text) {
		Range end = element.endSourceRange();
		if (end.isTracked() && !end.isImplicit()) {
			return end.endPos();
		}
		// The parser ended the element without an end tag: it may hold the rest of the text.
		return text.length();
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

	private static Document parseFragment(String html) {
		Document document = Jsoup.parseBodyFragment(html);
		document.outputSettings().prettyPrint(false);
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
