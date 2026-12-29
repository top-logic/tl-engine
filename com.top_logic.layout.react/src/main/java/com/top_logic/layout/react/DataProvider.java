/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.layout.react.servlet.ReactServlet;

/**
 * Interface for React controls that serve binary data to the client.
 *
 * <p>
 * Controls implementing this interface can provide binary data (e.g. audio, images) for download by
 * the React client via the {@code /react-api/data} endpoint. The {@link ReactServlet} dispatches
 * incoming GET requests to the appropriate control based on the {@code controlId} parameter.
 * </p>
 */
public interface DataProvider {

	/** Path of the data endpoint below the context path, followed by the query parameters. */
	String DATA_PATH = "/react-api/data?";

	/** Parameter of a {@link #dataUrl(ReactContext, String, String) data URL} naming the control. */
	String CONTROL_ID_PARAM = "controlId";

	/** Parameter of a {@link #dataUrl(ReactContext, String, String) data URL} naming the window. */
	String WINDOW_NAME_PARAM = "windowName";

	/** Parameter of a {@link #dataUrl(ReactContext, String, String) data URL} naming the item. */
	String KEY_PARAM = "key";

	/**
	 * The start of every URL of the data endpoint of the given context, up to the query
	 * parameters.
	 */
	static String dataUrlBase(ReactContext context) {
		return context.getContextPath() + DATA_PATH;
	}

	/**
	 * The URL the client fetches an item of a control from, answered by
	 * {@link #getDownloadData(String)} of that control.
	 *
	 * @param context
	 *        The context the control is displayed in.
	 * @param controlId
	 *        The ID of the control.
	 * @param key
	 *        The key of the item, the last parameter of the URL; {@code null} for the URL without
	 *        a key.
	 */
	static String dataUrl(ReactContext context, String controlId, String key) {
		StringBuilder result = new StringBuilder(dataUrlBase(context));
		result.append(CONTROL_ID_PARAM).append('=').append(encode(controlId));
		result.append('&').append(WINDOW_NAME_PARAM).append('=').append(encode(context.getWindowName()));
		if (key != null) {
			result.append('&').append(KEY_PARAM).append('=').append(encode(key));
		}
		return result.toString();
	}

	private static String encode(String value) {
		return URLEncoder.encode(value, StandardCharsets.UTF_8);
	}

	/**
	 * Returns the binary data for the given key, or {@code null} if no data is available.
	 *
	 * @param key
	 *        Identifies the requested data item. May be {@code null} for controls that serve a
	 *        single item.
	 * @return The binary data, or {@code null}.
	 */
	BinaryData getDownloadData(String key);

	/**
	 * Whether the browser must save the given item instead of displaying it.
	 *
	 * <p>
	 * An item displayed by the browser runs with the origin of the application. A control that serves
	 * content of its users therefore answers <code>true</code> for everything but the types it knows to
	 * be harmless.
	 * </p>
	 *
	 * @param key
	 *        The key the item was requested with, see {@link #getDownloadData(String)}.
	 * @param data
	 *        What {@link #getDownloadData(String)} returned for the key.
	 * @return Whether the item is sent as an attachment with its {@link BinaryData#getName() name}. By
	 *         default, <code>false</code>.
	 */
	default boolean isAttachment(String key, BinaryData data) {
		return false;
	}

}
