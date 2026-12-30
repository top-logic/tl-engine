/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config;

import com.top_logic.basic.config.Location;
import com.top_logic.basic.config.LocationImpl;
import com.top_logic.basic.exception.I18NException;
import com.top_logic.basic.util.ResKey;

/**
 * The error of a TL-Script that cannot be read, with its place in the script.
 *
 * <p>
 * The {@link #getErrorKey() error key} names the place as well, for a caller that only reports the
 * message. A caller that shows the place itself uses {@link #getLine()}, {@link #getColumn()} and
 * {@link #getDetail()}.
 * </p>
 *
 * @see ScriptParser
 */
public class ScriptSyntaxException extends I18NException {

	/**
	 * What cannot be read.
	 */
	public enum Kind {
		/** The tokens of the script do not form an expression. */
		SYNTAX,

		/** The script contains a character the language does not have. */
		LEXICAL;
	}

	private final Kind _kind;

	private final int _line;

	private final int _column;

	private final ResKey _detail;

	/**
	 * Creates a {@link ScriptSyntaxException}.
	 *
	 * @param kind
	 *        See {@link #getKind()}.
	 * @param line
	 *        See {@link #getLine()}.
	 * @param column
	 *        See {@link #getColumn()}.
	 * @param detail
	 *        See {@link #getDetail()}.
	 * @param cause
	 *        The error of the parser, <code>null</code> if the parser itself found none.
	 */
	ScriptSyntaxException(Kind kind, int line, int column, ResKey detail, Throwable cause) {
		super(withLocation(line, column, detail), cause);
		_kind = kind;
		_line = line;
		_column = column;
		_detail = detail;
	}

	private static ResKey withLocation(int line, int column, ResKey detail) {
		return line == Location.NO_LINE ? detail : LocationImpl.location(null, line, column).withLocation(detail);
	}

	/**
	 * What kind of error it is.
	 */
	public Kind getKind() {
		return _kind;
	}

	/**
	 * The line of the script the error is found in, starting at 1; {@link Location#NO_LINE} if the
	 * error has no place.
	 */
	public int getLine() {
		return _line;
	}

	/**
	 * The column of the script the error is found in, starting at 1; {@link Location#NO_COLUMN} if
	 * the error has no place.
	 */
	public int getColumn() {
		return _column;
	}

	/**
	 * The description of the error without its place.
	 */
	public ResKey getDetail() {
		return _detail;
	}

}
