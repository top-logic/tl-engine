/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.html;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.layout.react.DataProvider;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactCommandHandler;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.util.error.TopLogicException;

/**
 * A read-only control that displays an HTML fragment.
 *
 * <p>
 * Renders as a {@code TLHtml} React component. The control shows either the HTML fragment given to
 * {@link #setHtml(String)} or the message given to {@link #setError(String)} - whichever was set
 * last; setting one clears the other.
 * </p>
 *
 * <p>
 * The fragment reaches the browser as it stands. Whether its content may be shown is decided by the
 * caller: the fragment passed to {@link #setHtml(String)} is the one that is published, and a
 * fragment the caller rejects is reported through {@link #setError(String)} instead.
 * </p>
 *
 * <p>
 * The {@link #DISPLAY display mode} chosen at construction time decides how the fragment is shown -
 * {@link #DISPLAY_INLINE} inserts it into the page around it, {@link #DISPLAY_DOCUMENT} shows it in
 * a frame of its own, {@link #DISPLAY_THUMBNAIL} shows that frame scaled down to a preview. Only
 * content inserted into the page travels with the state: {@link #HTML}
 * carries the fragment in {@link #DISPLAY_INLINE} and stays empty in the other modes, where a frame
 * fetches the content from the data endpoint this control serves as a {@link DataProvider} instead.
 * The document is thus a resource of its own with an address the frame can be pointed at and
 * reloaded from, and it crosses the wire once rather than twice. The data endpoint serves it with
 * {@link com.top_logic.layout.react.servlet.ReactServlet#DOCUMENT_POLICY}, so it loads nothing from
 * another origin. Which content that address
 * delivers is told by {@link #DATA_REVISION}, which changes with every content: the frame carries
 * the current revision in its URL, so a replaced document is fetched rather than taken from the
 * browser cache.
 * </p>
 *
 * <p>
 * A document is shown with a print button when {@link #PRINT} is set; the button hands the frame to
 * the browser's print dialog. A thumbnail is a picture of a document rather than the document
 * itself and carries no such button, so {@link #PRINT} has no effect on it. Its frame is laid out at
 * {@link #THUMBNAIL_WIDTH} by {@link #THUMBNAIL_HEIGHT} CSS pixels and scaled down to the space the
 * preview is given, which keeps the aspect ratio of the two.
 * </p>
 *
 * <p>
 * A link of inline content that carries a {@link #LINK_ATTRIBUTE} is followed by the
 * {@link LinkHandler} given to {@link #setLinkHandler(LinkHandler)} rather than by the browser: a
 * click on it sends the value of the attribute to the server, which hands it to the handler. The
 * link's own target is a section of the content ({@code #section}) or none; the client scrolls to
 * that section once the content the handler leads to is displayed. A link to a section of the
 * displayed content scrolls to that section without changing the address of the page.
 * </p>
 *
 * <p>
 * An element of the content that carries a {@link #RESOURCE_ATTRIBUTE} - an image, a link to a
 * file - refers to a resource the control serves itself, e.g. an image stored beside a text: the
 * value of the attribute is the key of the resource for the {@link ResourceHandler} given to
 * {@link #setResourceHandler(ResourceHandler)}. The control gives such an element the URL of the
 * data endpoint serving that resource, a link in its {@code href}, any other element in its
 * {@code src}, so that the resource is shown in every display mode. Without a handler, such an
 * element stays without URL.
 * </p>
 */
public class ReactHtmlControl extends ReactControl implements DataProvider {

	/** Name of the React component this control renders as. */
	private static final String COMPONENT = "TLHtml";

	/** State key holding the display mode, one of the {@code DISPLAY_}-prefixed constants. */
	public static final String DISPLAY = "display";

	/** State key holding the HTML fragment inserted into the page in {@link #DISPLAY_INLINE}. */
	public static final String HTML = "html";

	/** State key holding the message shown instead of a fragment that cannot be displayed. */
	public static final String ERROR = "error";

	/** State key whose value changes each time the displayed content is replaced. */
	public static final String DATA_REVISION = "dataRevision";

	/** State key telling whether a document is shown with a button that prints it. */
	public static final String PRINT = "print";

	/** State key holding the width in CSS pixels a thumbnail lays its content out at. */
	public static final String THUMBNAIL_WIDTH = "thumbnailWidth";

	/** State key holding the height in CSS pixels a thumbnail lays its content out at. */
	public static final String THUMBNAIL_HEIGHT = "thumbnailHeight";

	/**
	 * State key telling whether links carrying a {@link #LINK_ATTRIBUTE} are followed by a
	 * {@link LinkHandler}.
	 */
	public static final String FOLLOWS_LINKS = "followsLinks";

	/**
	 * Attribute of a link in the content whose value names the target a {@link LinkHandler}
	 * follows, rather than the browser.
	 */
	public static final String LINK_ATTRIBUTE = "data-tl-link";

	/**
	 * Attribute of an element in the content whose value is the key of a resource the
	 * {@link ResourceHandler} of the control delivers, see
	 * {@link #setResourceHandler(ResourceHandler)}.
	 */
	public static final String RESOURCE_ATTRIBUTE = "data-tl-resource";

	/** Command following a link of the content, see {@link FollowLinkArguments}. */
	public static final String FOLLOW_LINK_COMMAND = "followLink";

	/** {@link #DISPLAY} mode inserting the fragment into the page around it. */
	public static final String DISPLAY_INLINE = "inline";

	/** {@link #DISPLAY} mode showing the fragment as a page of its own. */
	public static final String DISPLAY_DOCUMENT = "document";

	/** {@link #DISPLAY} mode showing a scaled-down preview of the fragment. */
	public static final String DISPLAY_THUMBNAIL = "thumbnail";

	/** The content type the document served from the data endpoint is delivered with. */
	private static final String DOCUMENT_CONTENT_TYPE = "text/html; charset=UTF-8";

	/** The name the document served from the data endpoint is delivered under. */
	private static final String DOCUMENT_NAME = "document.html";

	/** The element of a link, whose URL is its {@link #HREF}. */
	private static final String LINK_ELEMENT = "a";

	/** The attribute of a link holding its URL. */
	private static final String HREF = "href";

	/** The attribute of an embedded element holding its URL. */
	private static final String SRC = "src";

	/** The start of the source of a complete document, rather than a fragment of one. */
	private static final String DOCUMENT_START = "<html";

	private final String _display;

	/** The content as given to {@link #setHtml(String)}. */
	private String _source = "";

	/** The content displayed: the {@link #_source} with the URLs of its resources. */
	private String _html = "";

	private String _error;

	private int _dataRevision;

	private LinkHandler _linkHandler;

	private ResourceHandler _resourceHandler;

	/**
	 * Callback following a link of the displayed content, see
	 * {@link ReactHtmlControl#setLinkHandler(LinkHandler)}.
	 */
	@FunctionalInterface
	public interface LinkHandler {

		/**
		 * Called when the user clicked a link carrying a {@link ReactHtmlControl#LINK_ATTRIBUTE}.
		 *
		 * @param link
		 *        The value of the attribute.
		 * @throws TopLogicException
		 *         If the reaction fails in a way the user can act on; reported to the client (and
		 *         to a scripted replay).
		 */
		void linkFollowed(String link);
	}

	/**
	 * Delivers the resources the displayed content refers to, see
	 * {@link ReactHtmlControl#setResourceHandler(ResourceHandler)}.
	 */
	@FunctionalInterface
	public interface ResourceHandler {

		/**
		 * The resource of the given key.
		 *
		 * @param key
		 *        The value of a {@link ReactHtmlControl#RESOURCE_ATTRIBUTE} of the content.
		 * @return The content of the resource, {@code null} if there is no resource of that key.
		 */
		BinaryData getResource(String key);
	}

	/**
	 * Creates a {@link ReactHtmlControl} showing nothing.
	 *
	 * @param display
	 *        The display mode, one of the {@code DISPLAY_}-prefixed constants.
	 * @param print
	 *        Whether a document is shown with a button that prints it.
	 * @param cssClass
	 *        Additional CSS class to append to the classes of the design system, or {@code null}.
	 * @param thumbnailWidth
	 *        The width in CSS pixels a thumbnail lays its content out at.
	 * @param thumbnailHeight
	 *        The height in CSS pixels a thumbnail lays its content out at.
	 */
	public ReactHtmlControl(ReactContext context, String display, boolean print, String cssClass,
			int thumbnailWidth, int thumbnailHeight) {
		super(context, null, COMPONENT);
		_display = display;
		putState(DISPLAY, display);
		putState(HTML, _html);
		putState(ERROR, null);
		putState(DATA_REVISION, _dataRevision);
		putState(PRINT, print);
		putState(THUMBNAIL_WIDTH, thumbnailWidth);
		putState(THUMBNAIL_HEIGHT, thumbnailHeight);
		putState(FOLLOWS_LINKS, false);
		setCssClass(cssClass);
	}

	/**
	 * Sets the handler following the links of the content that carry a {@link #LINK_ATTRIBUTE}.
	 *
	 * @param handler
	 *        The handler, {@code null} to let the browser follow such links.
	 */
	public void setLinkHandler(LinkHandler handler) {
		_linkHandler = handler;
		putState(FOLLOWS_LINKS, handler != null);
	}

	/**
	 * Sets the handler delivering the resources the content refers to by a
	 * {@link #RESOURCE_ATTRIBUTE}, and gives the elements referring to them their URLs.
	 *
	 * @param handler
	 *        The handler, {@code null} to leave such elements without URL.
	 */
	public void setResourceHandler(ResourceHandler handler) {
		_resourceHandler = handler;
		update(_source, _error);
	}

	/**
	 * Follows a link of the content the user clicked.
	 */
	@ReactCommandHandler(FOLLOW_LINK_COMMAND)
	void handleFollowLink(FollowLinkArguments args) {
		LinkHandler handler = _linkHandler;
		if (handler == null) {
			return;
		}
		handler.linkFollowed(args.getLink());
	}

	/**
	 * Displays the given HTML fragment and clears the message set before.
	 *
	 * @param html
	 *        The fragment to display, or {@code null} to display nothing.
	 */
	public void setHtml(String html) {
		update(html != null ? html : "", null);
	}

	/**
	 * Displays the given message in place of a fragment and clears the fragment set before.
	 *
	 * @param message
	 *        The message to display, or {@code null} to display nothing.
	 */
	public void setError(String message) {
		update("", message);
	}

	/**
	 * Publishes the content to display and the message taking its place, and announces that the
	 * document served from the data endpoint is another one.
	 *
	 * <p>
	 * The content itself is published only where the client inserts it into the page; a frame
	 * fetches it from the data endpoint, so sending it along would send it twice.
	 * </p>
	 */
	private void update(String source, String error) {
		Object tx = beginUpdate();
		_source = source;
		_html = withResourceUrls(source);
		_error = error;
		_dataRevision++;
		putState(HTML, DISPLAY_INLINE.equals(_display) ? _html : "");
		putState(ERROR, error);
		putState(DATA_REVISION, _dataRevision);
		commitUpdate(tx);
	}

	/**
	 * The given content with the URL of its resource in each element carrying a
	 * {@link #RESOURCE_ATTRIBUTE}.
	 *
	 * <p>
	 * Content without such an element, and any content while there is no {@link ResourceHandler},
	 * is returned as it stands.
	 * </p>
	 */
	private String withResourceUrls(String source) {
		if (_resourceHandler == null || !source.contains(RESOURCE_ATTRIBUTE)) {
			return source;
		}
		boolean document = source.toLowerCase(Locale.ROOT).contains(DOCUMENT_START);
		Document parsed = document ? Jsoup.parse(source) : Jsoup.parseBodyFragment(source);
		parsed.outputSettings().prettyPrint(false);
		for (Element element : parsed.select("[" + RESOURCE_ATTRIBUTE + "]")) {
			String url = resourceUrl(element.attr(RESOURCE_ATTRIBUTE));
			element.attr(LINK_ELEMENT.equals(element.normalName()) ? HREF : SRC, url);
		}
		return document ? parsed.outerHtml() : parsed.body().html();
	}

	/**
	 * The URL the client fetches the resource of the given key from.
	 *
	 * @see #getDownloadData(String)
	 */
	public String resourceUrl(String key) {
		return DataProvider.dataUrl(getReactContext(), getID(), key);
	}

	/**
	 * The content currently displayed, as the document a frame of this control fetches, or a
	 * resource the content refers to.
	 *
	 * @param key
	 *        {@code null} for the document, the value of a {@link #RESOURCE_ATTRIBUTE} for a
	 *        resource of the content.
	 * @return The document, the resource the {@link ResourceHandler} delivers, {@code null} for a
	 *         resource without a handler or a key the handler knows no resource of.
	 */
	@Override
	public BinaryData getDownloadData(String key) {
		if (key == null) {
			return BinaryDataFactory.createBinaryData(_html.getBytes(StandardCharsets.UTF_8), DOCUMENT_CONTENT_TYPE,
				DOCUMENT_NAME);
		}
		ResourceHandler handler = _resourceHandler;
		return handler == null ? null : handler.getResource(key);
	}

}
