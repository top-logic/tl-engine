/*
 * SPDX-FileCopyrightText: 2024 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations.binary;

import static com.top_logic.model.search.expr.CallReference.*;
import static com.top_logic.model.search.expr.SearchExpression.*;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;

import jakarta.activation.MimeType;
import jakarta.activation.MimeTypeParseException;

import com.fasterxml.jackson.databind.MappingIterator;
import com.fasterxml.jackson.dataformat.csv.CsvMapper;
import com.fasterxml.jackson.dataformat.csv.CsvParser;
import com.fasterxml.jackson.dataformat.csv.CsvSchema;

import com.top_logic.basic.ExceptionUtil;
import com.top_logic.basic.io.binary.BinaryDataSource;
import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.util.error.TopLogicException;

/**
 * Parser for CSV data.

 */
final class ParseCSV {

	/**
	 * iso-8859-1 constant for reading Strings.
	 */
	public static final String ISO_8859 = "iso-8859-1";

	/**
	 * Default separator for column.
	 */
	static final String DEFAULT_COLUMN_SEPARATOR = ";";

	/**
	 * Default separator for lines.
	 */
	static final String DEFAULT_LINE_SEPARATOR = "\n";

	/**
	 * Default character enclosing a value that contains a separator.
	 */
	static final String DEFAULT_QUOTE_CHAR = "\"";

	/**
	 * Default escape character.
	 */
	private static final char DEFAULT_ESCAPE_CHAR = '\\';

	/**
	 * Parses the given CSV data.
	 *
	 * @param parserByColumn
	 *        Map from a column name to the function converting its values, may be <code>null</code>.
	 * @return The rows, each as list of values, if <code>raw</code> is set, otherwise as map from column
	 *         name to value.
	 */
	static List<?> parse(Object input, Object parserByColumn, Object columnSeparator, Object lineSeparator,
			Object quoteChar, boolean trimSpaces, boolean raw, EvalContext definitions) {
		if (input == null) {
			return null;
		}

		List<List<String>> result = parse(input, asChar(columnSeparator, DEFAULT_COLUMN_SEPARATOR),
			asString(lineSeparator, DEFAULT_LINE_SEPARATOR), asChar(quoteChar, DEFAULT_QUOTE_CHAR), trimSpaces);

		if (raw) {
			return result;
		} else {
			List<Map<String, Object>> mapedResult = new ArrayList<>();
			Map<String, SearchExpression> parsers = createParseMap(parserByColumn);
			List<String> header = result.get(0);
			for (int i = 1; i < result.size(); ++i) {
				List<String> row = result.get(i);
				Map<String, Object> maped = new HashMap<>();

				for (int j = 0; j < header.size(); ++j) {
					String key = header.get(j);
					if (j < row.size()) {
						String rawValue = row.get(j);
						if (parsers.containsKey(key)) {
							SearchExpression parser = parsers.get(key);
							maped.put(key, parser.eval(definitions, rawValue));

						} else {
							maped.put(key, rawValue);
						}
					} else {
						maped.put(key, "");
					}
				}
				mapedResult.add(maped);
			}
			return mapedResult;
		}
	}

	private static Map<String, SearchExpression> createParseMap(Object parserByColumn) {
		Map<String, SearchExpression> result = new HashMap<>();
		if (parserByColumn != null) {
			Map<?, ?> parsers = asMap(CALL, parserByColumn);
			for (Entry<?, ?> entry : parsers.entrySet()) {
				String column = asString(entry.getKey());
				SearchExpression parser = asSearchExpression(entry.getValue());
				result.put(column, parser);
			}
		}
		return result;
	}

	private static List<List<String>> parse(Object input, char columnSeparator, String lineSeparator, char quoteChar,
			boolean trimSpaces) {
		try {
			BinaryDataSource data = (BinaryDataSource) input;

			MimeType mimeType = new MimeType(data.getContentType());
			String charset = mimeType.getParameter("charset");
			if (charset == null) {
				charset = ISO_8859;
			}

			try (InputStream in = data.toData().getStream()) {
				CsvSchema csvSchema = createSchema(columnSeparator, lineSeparator, quoteChar);
				InputStreamReader streamReader = new InputStreamReader(in, charset);
				MappingIterator<List<String>> iterator = createIterator(streamReader, csvSchema, trimSpaces);
				List<List<String>> all = iterator.readAll();
				return all;
			}
		} catch (IOException | MimeTypeParseException ex) {
			throw new TopLogicException(I18NConstants.ERROR_CONVERSION_FAILED__MSG_EXPR
				.fill(ExceptionUtil.reasonKey(ex), CALL),
				ex);
		}
	}

	private static char asChar(Object value, String defaultValue) {
		return asString(value, defaultValue).charAt(0);
	}

	private static CsvSchema createSchema(char columnSeparator, String lineSeparator, char quoteChar) {
		CsvSchema csvSchema = CsvSchema.emptySchema();

		csvSchema = csvSchema
			.withColumnSeparator(columnSeparator)
			.withLineSeparator(lineSeparator)
			.withEscapeChar(DEFAULT_ESCAPE_CHAR)
			.withQuoteChar(quoteChar);

		return csvSchema;
	}

	private static MappingIterator<List<String>> createIterator(InputStreamReader streamReader, CsvSchema csvSchema,
			boolean trimSpaces) {
		CsvMapper csvMapper = new CsvMapper();
		MappingIterator<List<String>> iterator = null;
		try {
			if (trimSpaces) {
				iterator = csvMapper
					.readerForListOf(String.class)
					.with(CsvParser.Feature.WRAP_AS_ARRAY)
					.with(CsvParser.Feature.TRIM_SPACES)
					.with(csvSchema)
					.readValues(streamReader);

			} else {
				iterator = csvMapper
					.readerForListOf(String.class)
					.with(CsvParser.Feature.WRAP_AS_ARRAY)
					.with(csvSchema)
					.readValues(streamReader);
			}

			return iterator;
		} catch (IOException ex) {
			throw new TopLogicException(I18NConstants.ERROR_CONVERSION_FAILED__MSG_EXPR
				.fill(ExceptionUtil.reasonKey(ex), CALL),
				ex);
		}
	}

}
