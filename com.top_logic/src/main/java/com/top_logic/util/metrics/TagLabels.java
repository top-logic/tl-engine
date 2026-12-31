/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.metrics;

import java.util.HashMap;
import java.util.Map;

import com.top_logic.basic.util.ResKey;

/**
 * Names of the values of tags for users.
 *
 * <p>
 * A value without a name of its own, e.g. the name of a task, is displayed as it is.
 * </p>
 */
public class TagLabels {

	private static final Map<String, ResKey> LABELS = new HashMap<>();

	static {
		LABELS.put("heap", I18NConstants.TAG_HEAP);
		LABELS.put("nonheap", I18NConstants.TAG_NON_HEAP);
		LABELS.put("success", I18NConstants.TAG_SUCCESS);
		LABELS.put("rejected", I18NConstants.TAG_REJECTED);
		LABELS.put("conflict", I18NConstants.TAG_CONFLICT);
		LABELS.put("warning", I18NConstants.TAG_WARNING);
		LABELS.put("failure", I18NConstants.TAG_FAILURE);
		LABELS.put("error", I18NConstants.TAG_ERROR);
		LABELS.put("canceled", I18NConstants.TAG_CANCELED);
		LABELS.put("fatal", I18NConstants.TAG_FATAL);
		LABELS.put("warn", I18NConstants.TAG_WARN);
		LABELS.put("password", I18NConstants.TAG_PASSWORD);
		LABELS.put("second-factor", I18NConstants.TAG_SECOND_FACTOR);
		LABELS.put("passkey", I18NConstants.TAG_PASSKEY);
		LABELS.put("external", I18NConstants.TAG_EXTERNAL);
		LABELS.put("api", I18NConstants.TAG_API);
		LABELS.put("read", I18NConstants.TAG_READ);
		LABELS.put("write", I18NConstants.TAG_WRITE);
		LABELS.put("other", I18NConstants.TAG_OTHER);
	}

	/**
	 * The name of the given value of a tag.
	 */
	public static ResKey label(String tagValue) {
		ResKey label = LABELS.get(tagValue);
		return label == null ? ResKey.text(tagValue) : label;
	}

	/**
	 * The names of the given values of tags, separated by commas.
	 *
	 * @param tags
	 *        The values by the names of the tags, at least one.
	 */
	public static ResKey label(Map<String, String> tags) {
		ResKey result = null;
		for (String value : tags.values()) {
			ResKey label = label(value);
			result = result == null ? label : I18NConstants.TAGS__FIRST_NEXT.fill(result, label);
		}
		return result;
	}

}
