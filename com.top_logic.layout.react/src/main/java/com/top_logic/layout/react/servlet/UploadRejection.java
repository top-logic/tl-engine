/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.servlet;

import java.util.List;

import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.react.I18NConstants;
import com.top_logic.layout.react.control.upload.UploadSupport;

/**
 * Why the client did not transmit files the user chose for an upload.
 *
 * <p>
 * The client reports the {@link #wireName()} of the reason, the message for the user is produced
 * here.
 * </p>
 */
enum UploadRejection {

	/** A file exceeds the size limit of the control it was chosen for. */
	TOO_LARGE("tooLarge") {
		@Override
		public ResKey message(List<String> names, long limit) {
			return I18NConstants.ERROR_UPLOAD_TOO_LARGE__LIMIT.fill(UploadSupport.sizeLabel(limit));
		}
	},

	/** A folder was dropped, which holds no content of its own. */
	FOLDER("folder") {
		@Override
		public ResKey message(List<String> names, long limit) {
			return I18NConstants.ERROR_UPLOAD_FOLDER__NAMES.fill(String.join(", ", names));
		}
	};

	private final String _wireName;

	private UploadRejection(String wireName) {
		_wireName = wireName;
	}

	/**
	 * The name the client reports this reason under. Must match the {@code UPLOAD_REJECTED}
	 * constants in {@code tl-react-bridge.ts}.
	 */
	public String wireName() {
		return _wireName;
	}

	/**
	 * The message telling the user why the upload was refused.
	 *
	 * @param names
	 *        The names of the refused files or folders.
	 * @param limit
	 *        The size limit in bytes of the control the files were chosen for.
	 */
	public abstract ResKey message(List<String> names, long limit);

	/**
	 * The reason with the given {@link #wireName()}, {@code null} if there is none.
	 */
	public static UploadRejection fromWire(Object wireName) {
		for (UploadRejection rejection : values()) {
			if (rejection.wireName().equals(wireName)) {
				return rejection;
			}
		}
		return null;
	}

}
