/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.generate;

import java.io.File;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.time.Year;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import javax.xml.parsers.DocumentBuilder;

import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;

import com.top_logic.basic.Environment;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.core.workspace.DependencyResolver;
import com.top_logic.basic.core.workspace.ModuleLayoutConstants;
import com.top_logic.basic.xml.DOMUtil;

/**
 * The copyright header the source files of a module have.
 *
 * <p>
 * The {@link #pattern()} that checks a file, and the comment written into a file are derived from the
 * same text. A module defines the text in the element {@value #CONFIG_ELEMENT} of its test
 * configuration. The modules of the engine have a common header, see {@link #defaultHeader(File)}.
 * </p>
 */
public final class CopyrightHeader {

	/** Placeholder for the year in the text of the header. */
	public static final String YEAR = "{year}";

	/** Notation of the {@link #YEAR} placeholder that is accepted as well. */
	private static final String YEAR_VARIABLE = "${year}";

	/** A year, or a range of years. */
	public static final String YEAR_REGEX = "\\d{4}(?:\\s?-\\s?\\d{4})?";

	/** Name of the element with the text of the header in the test configuration of a module. */
	public static final String CONFIG_ELEMENT = "copyright-header";

	/** Suffix of the files with the test configuration of a module. */
	private static final String TEST_CONFIG_SUFFIX = ".test.config.xml";

	/** Maven group of the engine, whose modules have the header {@link #ENGINE}. */
	private static final String ENGINE_GROUP = "com.top-logic";

	private static final String ENGINE_HOLDER = "Business Operation Systems GmbH";

	private static final CopyrightHeader ENGINE = parse(
		"SPDX-FileCopyrightText: " + YEAR + " (c) " + ENGINE_HOLDER + " <info@top-logic.com>\n"
			+ "\n"
			+ "SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0");

	/** White space and comment characters around the text of a line. */
	private static final String LINE_DECORATION = "[ \\t*/]*";

	/** End of a line, followed by any number of lines without text. */
	private static final String LINE_SEPARATOR = LINE_DECORATION + "\\R[\\s*/]*";

	private final List<String> _lines;

	private CopyrightHeader(List<String> lines) {
		_lines = lines;
	}

	/**
	 * Creates a {@link CopyrightHeader} from its text.
	 *
	 * @param text
	 *        The lines of the header without comment characters, with {@value #YEAR} in place of the
	 *        year. The indentation of the lines is ignored.
	 * @return <code>null</code>, if the given text is empty.
	 */
	public static CopyrightHeader parse(String text) {
		if (StringServices.isEmpty(text) || text.isBlank()) {
			return null;
		}
		return new CopyrightHeader(
			text.replace(YEAR_VARIABLE, YEAR).strip().lines().map(String::strip).toList());
	}

	/**
	 * The header of the given module, if it does not configure one: the header of the engine for a
	 * module of the engine.
	 *
	 * @param moduleDir
	 *        The directory with the POM of the module.
	 * @return <code>null</code> for a module that does not belong to the engine.
	 */
	public static CopyrightHeader defaultHeader(File moduleDir) throws IOException {
		return ENGINE_GROUP.equals(DependencyResolver.groupId(moduleDir)) ? ENGINE : null;
	}

	/**
	 * The header to write into a generated file.
	 *
	 * <p>
	 * A header or holder given by {@link FileGenerator#COPYRIGHT_HEADER_PROPERTY} or
	 * {@link FileGenerator#COPYRIGHT_HOLDER_PROPERTY} is used first, then the one configured in the
	 * module containing the file, then its {@link #defaultHeader(File)}.
	 * </p>
	 *
	 * @param file
	 *        The generated file, <code>null</code> if the source is not written to a file.
	 * @return <code>null</code>, if no header is known for the module of the file.
	 */
	public static CopyrightHeader forGeneratedFile(File file) throws IOException {
		CopyrightHeader header =
			parse(Environment.getSystemPropertyOrEnvironmentVariable(FileGenerator.COPYRIGHT_HEADER_PROPERTY, null));
		if (header != null) {
			return header;
		}

		String holder =
			Environment.getSystemPropertyOrEnvironmentVariable(FileGenerator.COPYRIGHT_HOLDER_PROPERTY, null);
		if (ENGINE_HOLDER.equals(holder)) {
			return ENGINE;
		}
		if (!StringServices.isEmpty(holder)) {
			return parse("Copyright (c) " + YEAR + " " + holder + ". All Rights Reserved");
		}

		File moduleDir = file == null ? null : moduleDir(file);
		if (moduleDir == null) {
			return null;
		}
		CopyrightHeader configured = configuredHeader(moduleDir);
		return configured != null ? configured : defaultHeader(moduleDir);
	}

	/**
	 * The directory of the innermost Maven project containing the given file.
	 */
	private static File moduleDir(File file) throws IOException {
		File dir = file.getCanonicalFile().getParentFile();
		while (dir != null && !new File(dir, DependencyResolver.POM_FILE).exists()) {
			dir = dir.getParentFile();
		}
		return dir;
	}

	private static CopyrightHeader configuredHeader(File moduleDir) throws IOException {
		File confDir =
			new File(new File(moduleDir, ModuleLayoutConstants.TEST_WEBAPP_DIR), ModuleLayoutConstants.CONF_PATH);
		File[] configs = confDir.listFiles((dir, name) -> name.endsWith(TEST_CONFIG_SUFFIX));
		if (configs == null) {
			return null;
		}
		Arrays.sort(configs);

		DocumentBuilder builder = DOMUtil.getDocumentBuilder();
		for (File config : configs) {
			NodeList headers;
			try {
				headers = builder.parse(config).getElementsByTagName(CONFIG_ELEMENT);
			} catch (SAXException ex) {
				throw new IOException("Cannot read test configuration '" + config + "'.", ex);
			}
			if (headers.getLength() > 0) {
				return parse(headers.item(0).getTextContent());
			}
		}
		return null;
	}

	/**
	 * The expression finding this header in a source file.
	 *
	 * <p>
	 * Each line must occur literally and completely. Between the lines, comment characters and white
	 * space are allowed. In place of {@value #YEAR}, a year or a range of years is accepted.
	 * </p>
	 */
	public Pattern pattern() {
		return Pattern.compile(
			_lines.stream()
				.filter(line -> !line.isEmpty())
				.map(CopyrightHeader::lineRegex)
				.collect(Collectors.joining(LINE_SEPARATOR, "^" + LINE_DECORATION, LINE_DECORATION + "$")),
			Pattern.MULTILINE);
	}

	private static String lineRegex(String line) {
		return Arrays.stream(line.split(Pattern.quote(YEAR), -1))
			.map(Pattern::quote)
			.collect(Collectors.joining(YEAR_REGEX));
	}

	/**
	 * Writes this header with the current year as comment of the given type.
	 */
	public void write(PrintWriter out, FileType type) {
		write(out, type, Year.now().toString());
	}

	private void write(PrintWriter out, FileType type, String year) {
		type.commentStart(out);
		for (String line : _lines) {
			type.commentLine(out, line.replace(YEAR, year));
		}
		type.commentStop(out);
	}

	/**
	 * The Java comment with this header and the current year.
	 */
	public String toComment() {
		return toComment(Year.now().toString());
	}

	/**
	 * The Java comment with this header.
	 *
	 * @param year
	 *        The year (or range of years) to insert for {@value #YEAR}.
	 */
	public String toComment(String year) {
		StringWriter buffer = new StringWriter();
		try (PrintWriter out = new PrintWriter(buffer)) {
			write(out, JavaFile.INSTANCE, year);
		}
		String nl = System.lineSeparator();
		return buffer.toString().lines().map(String::stripTrailing).collect(Collectors.joining(nl, "", nl));
	}

}
