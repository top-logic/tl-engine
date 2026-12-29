/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.dnd;

import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.BooleanDefault;
import com.top_logic.basic.config.annotation.defaults.StringDefault;
import com.top_logic.layout.view.command.UploadCommand;

/**
 * Configuration of one {@code <file-drop>} of an element: which files dragged from outside the
 * browser it accepts, when it applies, and what it does with each file.
 *
 * <p>
 * The {@link #getActions() actions} run once for each dropped file, with the file as their main
 * argument {@value UploadCommand#FILE_ARGUMENT}, or the one named by {@link #getAs()}. The files are
 * processed one after the other; a file that is refused or whose processing fails is reported to the
 * user, and the others are processed regardless.
 * </p>
 *
 * <p>
 * An element may declare several file drops: each file goes to the first one accepting it, so that
 * files of different types can be processed differently. The {@link #getRefuseIf() refusal function}
 * is also asked while the files are dragged. The browser gives access to the files only when they are
 * dropped, so the file is {@code null} then.
 * </p>
 *
 * <p>
 * Objects dragged out of another element are never given to a {@code <file-drop>}, but to a
 * {@link DropConfig}.
 * </p>
 *
 * @see DropBinding
 */
@TagName(FileDropConfig.TAG_NAME)
public interface FileDropConfig extends DropOperationConfig {

	/** The tag a {@link FileDropConfig} is written with in a list of drops. */
	String TAG_NAME = "file-drop";

	/** Configuration name for {@link #getAccept()}. */
	String ACCEPT = "accept";

	/** Configuration name for {@link #isMultiple()}. */
	String MULTIPLE = "multiple";

	/**
	 * The name of the argument holding the dropped file, the main argument of the
	 * {@link #getActions() actions} and a variable of the {@link #getRefuseIf() refusal function},
	 * where it is {@code null} as long as the files are dragged.
	 */
	@Override
	@Name(AS)
	@StringDefault(UploadCommand.FILE_ARGUMENT)
	String getAs();

	/**
	 * The accepted file types, as comma separated list (e.g. {@code "image/*,.pdf"}).
	 *
	 * <p>
	 * An entry is a MIME type ({@code application/pdf}), a MIME pattern ({@code image/*}) or a file
	 * extension ({@code .pdf}). Defaults to {@code "*"} (no restriction). The name of the file or the
	 * content type declared by the browser must match one of the entries; the content of the file is
	 * not inspected.
	 * </p>
	 */
	@Name(ACCEPT)
	@StringDefault("*")
	String getAccept();

	/**
	 * Whether several files may be dropped at once.
	 *
	 * <p>
	 * If not, this drop refuses several files dropped at once. Another drop or upload command of the
	 * element that takes several files may take them.
	 * </p>
	 */
	@Name(MULTIPLE)
	@BooleanDefault(true)
	boolean isMultiple();

}
