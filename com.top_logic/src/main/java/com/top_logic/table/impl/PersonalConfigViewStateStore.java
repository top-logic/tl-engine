/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.table.impl;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;

import com.top_logic.basic.io.HashingInputStream;
import com.top_logic.knowledge.service.db2.AbstractFlexDataManager;
import com.top_logic.knowledge.wrap.person.PersonalConfiguration;
import com.top_logic.table.FilterCodec;
import com.top_logic.table.TableId;
import com.top_logic.table.TableViewState;
import com.top_logic.table.ViewStateStore;

/**
 * {@link ViewStateStore} persisting the {@link TableViewStateCodec serializable subset} of a
 * {@link TableViewState} through the current user's {@link PersonalConfiguration}.
 *
 * <p>
 * The state is stored as a JSON value under a per-table key. When there is no personal
 * configuration available (e.g. no user session), loading yields {@code null} and saving is a
 * no-op, so a table simply falls back to its default state.
 * </p>
 */
public class PersonalConfigViewStateStore implements ViewStateStore {

	/** Shared stateless instance. */
	public static final PersonalConfigViewStateStore INSTANCE = new PersonalConfigViewStateStore();

	private static final String KEY_PREFIX = "tableView.";

	@Override
	public TableViewState load(TableId id, FilterCodec filters) {
		PersonalConfiguration config = PersonalConfiguration.getPersonalConfiguration();
		if (config == null) {
			return null;
		}
		Object json = config.getJSONValue(key(id));
		if (json instanceof Map<?, ?> map) {
			TableViewState state = new TableViewState();
			TableViewStateCodec.readInto(state, map, filters);
			return state;
		}
		return null;
	}

	@Override
	public void save(TableId id, TableViewState state, FilterCodec filters) {
		PersonalConfiguration config = PersonalConfiguration.getPersonalConfiguration();
		if (config == null) {
			return;
		}
		config.setJSONValue(key(id), TableViewStateCodec.toJson(state, filters));
	}

	/**
	 * The key the settings of the given table are stored under.
	 *
	 * <p>
	 * The {@link TableId} of a table without a configured key lists its columns. A key that would be
	 * longer than the {@link AbstractFlexDataManager#MAX_ATTRIBUTE_NAME_LENGTH storage} accepts ends
	 * with a hash of the whole key instead, so that it still identifies the table.
	 * </p>
	 */
	static String key(TableId id) {
		String key = KEY_PREFIX + id.value();
		if (key.length() <= AbstractFlexDataManager.MAX_ATTRIBUTE_NAME_LENGTH) {
			return key;
		}
		String suffix = "#" + hash(key);
		return key.substring(0, AbstractFlexDataManager.MAX_ATTRIBUTE_NAME_LENGTH - suffix.length()) + suffix;
	}

	private static String hash(String value) {
		try {
			MessageDigest digest = MessageDigest.getInstance(HashingInputStream.SHA_256);
			return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
		} catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException("Every Java platform provides " + HashingInputStream.SHA_256 + ".", ex);
		}
	}

}
