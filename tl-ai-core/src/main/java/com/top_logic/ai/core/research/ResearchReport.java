/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.research;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.top_logic.ai.core.citation.CitationValidator;
import com.top_logic.ai.core.citation.Finding;
import com.top_logic.ai.core.citation.ReadingList;
import com.top_logic.ai.core.session.Citation;
import com.top_logic.ai.tool.api.ReadSource;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.util.ResKey;
import com.top_logic.util.Resources;

/**
 * The document a research report is kept as: Markdown, written once when the report is kept.
 *
 * <p>
 * The report's links are validated against the reading list of the run tree
 * ({@link CitationValidator}), as the links of an answer are: a link to a source the run tree read
 * becomes a footnote marker {@code [n]}, any other link is reduced to its text. The document is the
 * question as its title, a line with the date, the effort and the status, the validated report, the
 * sources behind the footnotes as a numbered list, and the findings of the run tree.
 * </p>
 *
 * <p>
 * <b>Plain data, no references.</b> A source is written with its title, address, read date and the
 * passage the report quotes. The document does not link the archived copy of a page: the copy is
 * opened in the chat window only, which a document exported to a file is not.
 * </p>
 *
 * <p>
 * <b>Untrusted text.</b> The titles, passages and findings are the text of pages, so they are
 * escaped before they become Markdown. The report itself is the model's Markdown; the document kind
 * that renders it applies the application's HTML safety check.
 * </p>
 */
public final class ResearchReport {

	/** The status of a report that answers its question. */
	public static final String COMPLETE = "complete";

	/** The status of a report of a run that stopped before it had answered everything. */
	public static final String PARTIAL = "partial";

	/** The effort of a quick research. */
	public static final String QUICK = "quick";

	/** The effort of a standard research. */
	public static final String STANDARD = "standard";

	/** The effort of a deep research. */
	public static final String DEEP = "deep";

	/** The statuses a research report may be kept with. */
	public static final Set<String> STATUSES = Set.of(COMPLETE, PARTIAL);

	/** The efforts a research report may be kept with. */
	public static final Set<String> EFFORTS = Set.of(QUICK, STANDARD, DEEP);

	/** The longest name of the document; a longer question is cut. */
	static final int MAX_NAME = 120;

	/** A Markdown heading in the first line of a text. */
	private static final Pattern LEADING_HEADING = Pattern.compile("#{1,6}[ \\t]+([^\\n]*)\\n?");

	/** An ATX heading of level 1 to 5. */
	private static final Pattern HEADING = Pattern.compile("^( {0,3})(#{1,5})(?=[ \\t]|$)");

	/** The opening or closing line of a fenced code block. */
	private static final Pattern FENCE = Pattern.compile("^ {0,3}(`{3,}|~{3,})");

	/** What makes a text Markdown wherever it stands in a line. */
	private static final String INLINE_SPECIAL = "\\`*_[]<>|~";

	/** What makes a line a list item, a heading or a quote when it starts the line. */
	private static final Pattern BLOCK_START = Pattern.compile("^([#>+-]|\\d+[.)])");

	/**
	 * The document of a report.
	 *
	 * @param name
	 *        The name of the document: the question, cut to {@link ResearchReport#MAX_NAME}.
	 * @param markdown
	 *        Its Markdown.
	 * @param cited
	 *        How many sources the report cites.
	 * @param findings
	 *        How many findings the run tree recorded.
	 */
	public record Document(String name, String markdown, int cited, int findings) {
		// Value type only.
	}

	private ResearchReport() {
		// Static utility.
	}

	/**
	 * Writes the document of a research report.
	 *
	 * @param question
	 *        What the run answered.
	 * @param report
	 *        The report as the lead wrote it, Markdown with links to the sources it rests on.
	 * @param effort
	 *        One of {@link #EFFORTS}; empty or {@code null} when not given.
	 * @param status
	 *        One of {@link #STATUSES}; empty or {@code null} for complete.
	 * @param read
	 *        The reading list of the run tree.
	 * @param locale
	 *        The language of the headings and of the dates.
	 * @param zone
	 *        The time zone the dates are written in.
	 * @param now
	 *        The time the report is kept.
	 */
	public static Document write(String question, String report, String effort, String status, ReadingList read,
			Locale locale, ZoneId zone, Instant now) {
		Resources resources = Resources.getInstance(locale);
		DateTimeFormatter dates = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).withZone(zone);
		String title = oneLine(question);
		CitationValidator.Result validated = CitationValidator.validate(report, read, List.of());

		StringBuilder out = new StringBuilder();
		out.append("# ").append(escape(title)).append("\n\n");
		out.append('*').append(escape(resources.getString(I18NConstants.REPORT_META__DATE.fill(dates.format(now)))));
		ResKey effortLabel = effortLabel(lower(effort));
		if (effortLabel != null) {
			out.append(" · ").append(escape(resources.getString(effortLabel)));
		}
		out.append(" · ").append(escape(resources.getString(
			PARTIAL.equals(lower(status)) ? I18NConstants.PARTIAL : I18NConstants.COMPLETE)));
		out.append("*\n\n");
		out.append(belowTitle(withoutTitle(validated.text(), title)).strip()).append('\n');

		Map<String, Integer> footnotes = new HashMap<>();
		List<Citation> citations = validated.citations();
		if (!citations.isEmpty()) {
			out.append("\n## ").append(escape(resources.getString(I18NConstants.SOURCES))).append("\n\n");
			for (Citation citation : citations) {
				ReadSource source = read.find(citation.id());
				if (source != null) {
					footnotes.putIfAbsent(key(source.reference()), Integer.valueOf(citation.index()));
				}
				source(out, citation, source, resources, dates);
			}
		}

		List<Finding> findings = read.findings();
		if (!findings.isEmpty()) {
			out.append("\n## ").append(escape(resources.getString(I18NConstants.FINDINGS))).append("\n\n");
			for (Finding finding : findings) {
				out.append("- ").append(escapeLine(oneLine(finding.claim())));
				Integer footnote = footnotes.get(key(finding.source()));
				if (footnote != null) {
					out.append(" [").append(footnote).append(']');
				} else {
					out.append(" (").append(escape(oneLine(nonBlank(finding.sourceTitle(), finding.source()))))
						.append(')');
				}
				out.append('\n');
			}
		}
		return new Document(name(title), out.toString(), citations.size(), findings.size());
	}

	/**
	 * One entry of the list of sources: its title, linked for a web address, its address and when it
	 * was read, and the passage the report quotes.
	 */
	private static void source(StringBuilder out, Citation citation, ReadSource source, Resources resources,
			DateTimeFormatter dates) {
		String url = StringServices.nonNull(citation.url());
		String label = escape(oneLine(nonBlank(citation.label(), citation.id())));
		out.append(citation.index()).append(". ");
		boolean linked = ReadingList.isWebAddress(url) && url.chars().noneMatch(c -> c <= ' ' || c == '<' || c == '>');
		if (linked) {
			out.append('[').append(label).append("](<").append(url).append(">)");
		} else {
			out.append(label);
		}
		String separator = "  \n   ";
		if (linked) {
			out.append(separator).append('<').append(url).append('>');
			separator = " · ";
		}
		Instant readAt = source == null ? null : source.readAt();
		if (readAt != null) {
			out.append(separator)
				.append(escape(resources.getString(I18NConstants.READ_AT__DATE.fill(dates.format(readAt)))));
		}
		out.append('\n');
		String passage = oneLine(citation.passage());
		if (!passage.isEmpty()) {
			out.append("\n   > ").append(escapeLine(passage)).append('\n');
		}
		out.append('\n');
	}

	private static ResKey effortLabel(String effort) {
		switch (effort) {
			case QUICK:
				return I18NConstants.EFFORT_QUICK;
			case STANDARD:
				return I18NConstants.EFFORT_STANDARD;
			case DEEP:
				return I18NConstants.EFFORT_DEEP;
			default:
				return null;
		}
	}

	/**
	 * The report text without a first heading that only repeats the question, which the document
	 * already shows as its title.
	 */
	static String withoutTitle(String report, String question) {
		String text = report.stripLeading();
		Matcher heading = LEADING_HEADING.matcher(text);
		if (heading.lookingAt() && squeeze(heading.group(1)).equalsIgnoreCase(squeeze(question))) {
			return text.substring(heading.end()).stripLeading();
		}
		return report;
	}

	/**
	 * The report's headings one level lower, outside code: the question is the document's title, so
	 * the report's own {@code #} is a section of it, not a second title.
	 */
	static String belowTitle(String markdown) {
		StringBuilder out = new StringBuilder();
		String fence = null;
		for (String line : markdown.split("\n", -1)) {
			if (out.length() > 0) {
				out.append('\n');
			}
			Matcher opening = FENCE.matcher(line);
			if (opening.lookingAt()) {
				String marker = opening.group(1);
				if (fence == null) {
					fence = marker;
				} else if (marker.charAt(0) == fence.charAt(0) && marker.length() >= fence.length()
					&& line.strip().equals(marker)) {
					fence = null;
				}
				out.append(line);
				continue;
			}
			Matcher heading = fence == null ? HEADING.matcher(line) : null;
			if (heading != null && heading.lookingAt()) {
				out.append(heading.group(1)).append('#').append(line.substring(heading.group(1).length()));
			} else {
				out.append(line);
			}
		}
		return out.toString();
	}

	/** Text of a page or of the model as Markdown text that stands at the start of a line. */
	static String escapeLine(String text) {
		String escaped = escape(text);
		Matcher block = BLOCK_START.matcher(escaped);
		if (!block.lookingAt()) {
			return escaped;
		}
		String start = block.group(1);
		int last = start.length() - 1;
		return start.substring(0, last) + '\\' + escaped.substring(last);
	}

	/** Text of a page or of the model as Markdown text inside a line: nothing in it is markup. */
	static String escape(String text) {
		StringBuilder out = new StringBuilder(text.length());
		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);
			if (INLINE_SPECIAL.indexOf(c) >= 0) {
				out.append('\\');
			}
			out.append(c);
		}
		return out.toString();
	}

	private static String name(String title) {
		if (title.length() <= MAX_NAME) {
			return title;
		}
		return title.substring(0, MAX_NAME - 1).strip() + "…";
	}

	/** The key a source and a finding's source are matched by. */
	private static String key(String reference) {
		return reference == null ? "" : reference.strip().toLowerCase(Locale.ROOT);
	}

	private static String oneLine(String text) {
		return StringServices.nonNull(text).replaceAll("\\s+", " ").strip();
	}

	private static String squeeze(String text) {
		return text.replaceAll("[\\s*_]+", " ").strip();
	}

	private static String nonBlank(String value, String fallback) {
		return value == null || value.isBlank() ? StringServices.nonNull(fallback) : value;
	}

	private static String lower(String value) {
		return StringServices.nonNull(value).strip().toLowerCase(Locale.ROOT);
	}
}
