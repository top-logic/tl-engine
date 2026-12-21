/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.sbom.report;

import java.io.File;
import java.io.IOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;

/**
 * Writer of the libraries of a {@link DependencyReport} as CSV file with one line for each library.
 *
 * <p>
 * The file is written for spreadsheet programs: It starts with a byte order mark, without which Excel
 * does not recognize UTF-8, and no value is taken for a formula.
 * </p>
 */
public class CsvReportWriter {

	private static final char BYTE_ORDER_MARK = '\uFEFF';

	/**
	 * Characters starting a formula in a spreadsheet program, also in their full-width variants.
	 */
	private static final String FORMULA_START = "=+-@\uFF1D\uFF0B\uFF0D\uFF20";

	/** Whitespace, control and formatting characters. */
	private static final Pattern INVISIBLE = Pattern.compile("[\\s\\p{Cntrl}\\p{Z}\\p{Cf}]+");

	/** Character making a spreadsheet program take the value for a text. */
	private static final String TEXT_PREFIX = "'";

	/** The number of characters a cell can have in Excel. */
	private static final int MAX_LENGTH = 32767;

	private static final String LIST_SEPARATOR = ", ";

	private static final String PATH_SEPARATOR = " > ";

	private static final String[] HEADER = { "Area", "Kind", "Name", "Version", "Usage", "Directly used by",
		"Used by", "Example path", "Licenses", "License category", "Manufacturer", "Website", "Package URL",
		"Undetermined" };

	private final char _separator;

	/**
	 * Creates a {@link CsvReportWriter}.
	 *
	 * @param separator
	 *        The character between two values. Excel expects the list separator of the regional
	 *        settings, which is a semicolon in countries with a decimal comma.
	 */
	public CsvReportWriter(char separator) {
		_separator = separator;
	}

	/**
	 * Writes the given libraries to the given file.
	 */
	public void write(File file, List<LibraryEntry> entries) throws IOException {
		CSVFormat format = CSVFormat.EXCEL.builder().setDelimiter(_separator).get();
		try (Writer out = Files.newBufferedWriter(file.toPath(), StandardCharsets.UTF_8)) {
			out.write(BYTE_ORDER_MARK);
			try (CSVPrinter csv = new CSVPrinter(out, format)) {
				csv.printRecord((Object[]) HEADER);
				for (LibraryEntry entry : entries) {
					csv.printRecord(Arrays.stream(values(entry)).map(CsvReportWriter::protect));
				}
			}
		}
	}

	private static String[] values(LibraryEntry entry) {
		return new String[] {
			entry.getArea().getId(),
			entry.getKind().getLabel(),
			entry.getName(),
			entry.getVersion(),
			entry.isDirect() ? "direct" : "transitive",
			String.join(LIST_SEPARATOR, entry.getDirectModules()),
			String.join(LIST_SEPARATOR, entry.getModules()),
			entry.isDirect() ? "" : String.join(PATH_SEPARATOR, entry.getPath()),
			entry.getLicense(),
			entry.getLicenseCategory().getId(),
			entry.getManufacturer(),
			entry.getWebsite(),
			entry.getPackageUrl(),
			entry.getUndetermined()
		};
	}

	/**
	 * The given value as text in a single line that no spreadsheet program takes for a formula.
	 */
	static String protect(String value) {
		// Programs skip leading whitespace and invisible characters when they recognize a formula.
		String result = INVISIBLE.matcher(value).replaceAll(" ").strip();
		if (!result.isEmpty() && FORMULA_START.indexOf(result.charAt(0)) >= 0) {
			result = TEXT_PREFIX + result;
		}
		return result.length() > MAX_LENGTH ? result.substring(0, MAX_LENGTH) : result;
	}

}
