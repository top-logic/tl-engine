/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.form;

import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.defaults.IntDefault;
import com.top_logic.layout.react.control.upload.UploadArguments;

/**
 * The upload of images to a {@link ReactImageFieldControl}, with the place the images are put at.
 *
 * <p>
 * The browser names a tile by its key, which holds only for the control that issued it. A recorded
 * step names it by its position instead.
 * </p>
 */
@Label("Upload {foreach(files, ', ')} to '{target}'")
public interface ImageUploadArguments extends UploadArguments {

	/** @see #getReplace() */
	String REPLACE = "replace";

	/** @see #getAfter() */
	String AFTER = "after";

	/** @see #getReplaceIndex() */
	String REPLACE_INDEX = "replaceIndex";

	/** @see #getAfterIndex() */
	String AFTER_INDEX = "afterIndex";

	/**
	 * The {@link ReactImageFieldControl#IMAGE_KEY key} of the tile whose image is replaced, absent
	 * where its position names it.
	 */
	@Name(REPLACE)
	@Nullable
	String getReplace();

	/** @see #getReplace() */
	void setReplace(String value);

	/**
	 * The {@link ReactImageFieldControl#IMAGE_KEY key} of the tile after whose image the uploaded ones
	 * are inserted, absent where its position names it.
	 */
	@Name(AFTER)
	@Nullable
	String getAfter();

	/** @see #getAfter() */
	void setAfter(String value);

	/**
	 * The position of the image to replace, counted from {@code 0}; ignored where a
	 * {@link #getReplace() key} names it.
	 */
	@Name(REPLACE_INDEX)
	@IntDefault(ListedValueArguments.NO_INDEX)
	int getReplaceIndex();

	/** @see #getReplaceIndex() */
	void setReplaceIndex(int value);

	/**
	 * The position of the image to insert after, counted from {@code 0}; ignored where a
	 * {@link #getAfter() key} names it.
	 */
	@Name(AFTER_INDEX)
	@IntDefault(ListedValueArguments.NO_INDEX)
	int getAfterIndex();

	/** @see #getAfterIndex() */
	void setAfterIndex(int value);

}
