/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.basic;

import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.top_logic.basic.StringServices;

/**
 * The copyright header the source files of a module must have.
 *
 * <p>
 * Both the {@link #pattern()} that checks a file and the {@link #toComment(String) comment} written
 * into a file without the header are derived from the same text.
 * </p>
 *
 * @see TestComment.Config#getCopyrightHeader()
 */
final class CopyrightHeader {

	/** Placeholder for the year in the text of the header. */
	static final String YEAR = "{year}";

	/** A year, or a range of years. */
	static final String YEAR_REGEX = "\\d{4}(?:\\s?-\\s?\\d{4})?";

	/** White space and comment characters around the text of a line. */
	private static final String LINE_DECORATION = "[ \\t*/]*";

	/** End of a line, followed by any number of lines without text. */
	private static final String LINE_SEPARATOR = LINE_DECORATION + "\\R[\\s*/]*";

	private final List<String> _lines;

	private final Pattern _pattern;

	private CopyrightHeader(List<String> lines) {
		_lines = lines;
		_pattern = Pattern.compile(
			lines.stream()
				.filter(line -> !line.isEmpty())
				.map(CopyrightHeader::lineRegex)
				.collect(Collectors.joining(LINE_SEPARATOR, "^" + LINE_DECORATION, LINE_DECORATION + "$")),
			Pattern.MULTILINE);
	}

	/**
	 * Creates a {@link CopyrightHeader} from its text.
	 *
	 * @param text
	 *        The lines of the header without comment characters, with {@value #YEAR} in place of the
	 *        year. The indentation of the lines is ignored.
	 * @return <code>null</code>, if the given text is empty.
	 */
	static CopyrightHeader parse(String text) {
		if (StringServices.isEmpty(text) || text.isBlank()) {
			return null;
		}
		return new CopyrightHeader(text.strip().lines().map(String::strip).toList());
	}

	private static String lineRegex(String line) {
		return List.of(line.split(Pattern.quote(YEAR), -1)).stream()
			.map(Pattern::quote)
			.collect(Collectors.joining(YEAR_REGEX));
	}

	/**
	 * The expression finding this header in a source file.
	 *
	 * <p>
	 * Each line must occur literally and completely. Between the lines, comment characters and white
	 * space are allowed. In place of {@value #YEAR}, a year or a range of years is accepted.
	 * </p>
	 */
	Pattern pattern() {
		return _pattern;
	}

	/**
	 * The Java comment with this header.
	 *
	 * @param year
	 *        The year (or range of years) to insert for {@value #YEAR}.
	 */
	String toComment(String year) {
		String nl = System.lineSeparator();
		return _lines.stream()
			.map(line -> line.isEmpty() ? " *" : " * " + line.replace(YEAR, year))
			.collect(Collectors.joining(nl, "/*" + nl, nl + " */" + nl));
	}

}
