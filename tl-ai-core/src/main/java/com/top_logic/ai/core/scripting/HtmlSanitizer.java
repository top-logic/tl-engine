/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.scripting;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.regex.Pattern;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.TextNode;
import org.jsoup.safety.Cleaner;
import org.jsoup.safety.Safelist;

/**
 * Allow-list filter for HTML that was produced from model output.
 *
 * <p>
 * Everything the chat renders is text a model wrote, and a model writes down what
 * {@code webFetch} and the tool results put in front of it. Such text is attacker-controlled, it is
 * persisted with the conversation and it is rendered again on every reopen, so markup in it must
 * never reach the browser as anything but the formatting a Markdown answer needs.
 * </p>
 *
 * <p>
 * The filter keeps the elements Markdown and the extensions of
 * {@link com.top_logic.layout.form.format.CommonMark} produce - headings, lists, task list
 * checkboxes, tables, code, block quotes, {@code <del>}, {@code <ins>}, {@code <hr>} - and drops
 * everything else, every event-handler attribute, and every URL whose scheme is not {@code http},
 * {@code https} or {@code mailto}.
 * </p>
 *
 * <p>
 * Nothing that is left makes the browser ask another server before somebody clicked: such a request
 * could carry data of the user in its address. A picture stays only if its address is the path of a
 * picture file or a screenshot of this application. Any other picture becomes a link with its
 * alternative text and the server it leads to. The chat element applies the same rule to the answers
 * it renders itself.
 * </p>
 *
 * @see Converters#markdownToHtmlString(String)
 */
public class HtmlSanitizer {

	/**
	 * Base against which a relative URL is resolved for the scheme check.
	 *
	 * <p>
	 * jsoup validates a URL by resolving it and looking at the scheme of the result, so without a
	 * base every relative URL fails the check and loses its attribute. Relative URLs are normal
	 * here: a tool hands the model a root-relative reference (a screenshot,
	 * {@link com.top_logic.ai.core.screenshots.ScreenshotService#reference(String)}, an archived page,
	 * {@link com.top_logic.ai.core.citation.PageArchive#reference(String)}), and the model puts it in
	 * its answer, as a link of an older answer may still carry a path of the application. Resolving
	 * against a
	 * fixed {@code https} origin makes such a URL pass, while
	 * {@link Safelist#preserveRelativeLinks(boolean)} keeps the original relative form in the
	 * output. A scheme jsoup cannot resolve - {@code javascript:}, {@code data:}, {@code vbscript:}
	 * - does not resolve against this base either and is still rejected.
	 * </p>
	 */
	private static final String RESOLVE_BASE = "https://localhost/";

	private static final Safelist SAFELIST = createSafelist();

	/**
	 * The address of a picture of this application: a path without scheme, server and parameters that
	 * names a picture file or a {@link com.top_logic.ai.core.screenshots.ScreenshotService screenshot}.
	 *
	 * <p>
	 * Any other address of the application could answer with a redirect to another server. A backslash
	 * and a control character are not part of it, since a browser reads them as a slash or skips them.
	 * </p>
	 */
	private static final Pattern OWN_PICTURE = Pattern.compile(
		"(?!\\s|//)[^:?#;\\\\\\p{Cntrl}]*(?:\\.(?:png|jpe?g|gif|webp|avif|svg|ico|bmp)|/screenshot/[\\w-]+)",
		Pattern.CASE_INSENSITIVE);

	/**
	 * Keeps the renderer's own line breaks instead of re-indenting.
	 *
	 * <p>
	 * Pretty-printing would put {@code <br>} on a line of its own and add indentation between
	 * inline elements, which changes the spacing the reader sees.
	 * </p>
	 */
	private static final Document.OutputSettings OUTPUT = new Document.OutputSettings().prettyPrint(false);

	/**
	 * Drops everything from the given HTML that is not on the allow-list.
	 *
	 * @param html
	 *        Rendered HTML, may be <code>null</code>.
	 * @return The same document with unsafe elements, attributes and URLs removed;
	 *         <code>null</code> for a <code>null</code> input.
	 */
	public static String sanitize(String html) {
		if (html == null || html.isEmpty()) {
			return html;
		}
		Document clean = new Cleaner(SAFELIST).clean(Jsoup.parseBodyFragment(html, RESOLVE_BASE));
		clean.outputSettings(OUTPUT);
		for (Element picture : clean.select("img")) {
			if (!OWN_PICTURE.matcher(picture.attr("src")).matches()) {
				replaceByLink(picture);
			}
		}
		return clean.body().html();
	}

	/**
	 * Replaces a picture by a link naming the server its address leads to, or by its alternative text if
	 * there is no such server or the picture is itself the content of a link.
	 */
	private static void replaceByLink(Element picture) {
		String text = picture.attr("alt").strip();
		URI address = webAddress(picture.attr("src"));
		if (address == null || picture.closest("a") != null) {
			picture.replaceWith(new TextNode(text));
			return;
		}
		Element link = new Element("a")
			.attr("href", address.toString())
			.attr("target", "_blank")
			.attr("rel", "noopener noreferrer");
		link.text((text.isEmpty() ? "" : text + " ") + "(" + address.getRawAuthority() + ")");
		picture.replaceWith(link);
	}

	/** The given address if it names a server of the web, <code>null</code> otherwise. */
	private static URI webAddress(String src) {
		try {
			URI address = new URI(src.strip());
			String scheme = address.getScheme();
			boolean web = address.getHost() != null && address.getRawUserInfo() == null
				&& (scheme == null || scheme.equalsIgnoreCase("https") || scheme.equalsIgnoreCase("http"));
			return web ? address : null;
		} catch (URISyntaxException ex) {
			return null;
		}
	}

	private static Safelist createSafelist() {
		return Safelist.relaxed()
			// What the strikethrough, ins and table extensions emit, and the rule a thematic
			// break renders as. Safelist.relaxed() knows none of them.
			.addTags("del", "ins", "hr")

			// The box of a task list item (- [x] done). Whatever input arrives, it leaves as a
			// read-only checkbox, so no other kind of input can reach the page.
			.addTags("input")
			.addAttributes("input", "checked")
			.addEnforcedAttribute("input", "type", "checkbox")
			.addEnforcedAttribute("input", "disabled", "disabled")

			// Written by CommonMark for links that open in a new tab: the chat is a single-page
			// application, so a link that navigated the app window would discard the conversation.
			.addAttributes("a", "target", "rel")

			// The language marker on a fenced code block, which the syntax highlighting reads.
			.addAttributes("code", "class")
			.addAttributes("pre", "class")

			// Column alignment from a Markdown table header (|:---|---:|).
			.addAttributes("th", "align")
			.addAttributes("td", "align")

			// A link into the answer itself, e.g. [see below](#section).
			.addProtocols("a", "href", "#")

			// See RESOLVE_BASE: a root-relative link into this application stays relative.
			.preserveRelativeLinks(true);
	}

	private HtmlSanitizer() {
		// Static utility.
	}

}
