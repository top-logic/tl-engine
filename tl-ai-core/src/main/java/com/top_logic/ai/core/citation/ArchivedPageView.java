/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.citation;

import java.nio.charset.StandardCharsets;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Date;

import com.top_logic.ai.core.execution.model.ArchivedPage;
import com.top_logic.ai.core.scripting.Converters;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.xml.TagUtil;

/**
 * The copy of a web page that {@link PageArchive} kept when an agent run read it, as an HTML page a
 * person opens from the footnote of a web source.
 *
 * <p>
 * The page may have changed since the answer was written, or be gone. The copy is what the agent
 * read - the extracted text, not the original layout - under a line saying where it came from and
 * when.
 * </p>
 *
 * <p>
 * <b>The text is somebody else's.</b> It is rendered through {@link Converters#markdownToHtmlString},
 * which escapes raw HTML and filters what is left through the sanitizer's allow-list, and the page
 * declares a content security policy that loads nothing - no script, no image, no style sheet from
 * anywhere - and sends no referrer, so an archived page can neither act in this application's origin
 * nor tell its author that somebody opened it. The policy is declared in the page because the
 * response that carries it is the chat window's generic one.
 * </p>
 *
 * <p>
 * The caller decides who may open it, with {@link PageArchive#mayRead}.
 * </p>
 */
public final class ArchivedPageView {

	/** The content type of the page. */
	public static final String CONTENT_TYPE = "text/html; charset=utf-8";

	/** Nothing is loaded from anywhere; the page's own inline style is the only exception. */
	private static final String CONTENT_SECURITY_POLICY =
		"default-src 'none'; style-src 'unsafe-inline'; base-uri 'none'; form-action 'none'";

	private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'")
		.withZone(ZoneOffset.UTC);

	private ArchivedPageView() {
		// Static utility.
	}

	/** The copy as an HTML file. */
	public static BinaryData file(ArchivedPage page) {
		return BinaryDataFactory.createBinaryData(html(page).getBytes(StandardCharsets.UTF_8), CONTENT_TYPE);
	}

	/** The copy as a page: where it came from and when, then the text. */
	static String html(ArchivedPage page) {
		String url = page.getUrl() == null ? "" : page.getUrl();
		String title = page.getTitle() == null || page.getTitle().isBlank() ? url : page.getTitle();
		Date fetchedAt = page.getFetchedAt();
		String when = fetchedAt == null ? "" : TIME.format(fetchedAt.toInstant());
		StringBuilder html = new StringBuilder();
		html.append("<!DOCTYPE html><html><head><meta charset=\"utf-8\">")
			.append("<meta http-equiv=\"Content-Security-Policy\" content=\"").append(CONTENT_SECURITY_POLICY)
			.append("\">")
			.append("<meta name=\"referrer\" content=\"no-referrer\">")
			.append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">")
			.append("<title>").append(TagUtil.encodeXML(title)).append("</title>")
			.append("<style>")
			.append("body{font:15px/1.55 system-ui,sans-serif;max-width:46rem;margin:0 auto;padding:1rem 1.25rem;")
			.append("color:#1f2328;background:#fff}")
			.append(".archived{border:1px solid #d0d7de;border-radius:6px;background:#f6f8fa;padding:.6rem .8rem;")
			.append("margin-bottom:1.5rem;font-size:13px;color:#57606a}")
			.append(".archived a{color:#0969da;word-break:break-all}")
			.append("pre,code{white-space:pre-wrap;word-break:break-word}")
			.append("@media (prefers-color-scheme:dark){body{color:#e6edf3;background:#0d1117}")
			.append(".archived{background:#161b22;border-color:#30363d;color:#8b949e}.archived a{color:#4493f8}}")
			.append("</style></head><body>")
			.append("<div class=\"archived\">Archived copy of ");
		if (ReadingList.isWebAddress(url)) {
			html.append("<a href=\"").append(TagUtil.encodeXMLAttribute(url))
				.append("\" rel=\"noopener noreferrer\" target=\"_blank\">").append(TagUtil.encodeXML(url))
				.append("</a>");
		} else {
			html.append(TagUtil.encodeXML(url));
		}
		html.append(", as an agent read it");
		if (!when.isEmpty()) {
			html.append(" on ").append(TagUtil.encodeXML(when));
		}
		html.append(". The page may have changed since.</div>")
			.append("<h1>").append(TagUtil.encodeXML(title)).append("</h1>")
			.append(Converters.markdownToHtmlString(PageArchive.text(page)))
			.append("</body></html>");
		return html.toString();
	}
}
