/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react;

import java.util.Collection;

import jakarta.servlet.http.Part;

import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.react.control.upload.UploadArguments;
import com.top_logic.layout.react.control.upload.UploadSupport;
import com.top_logic.layout.react.servlet.ReactServlet;

import de.haumacher.msgbuf.data.DataObject;

/**
 * Interface for React controls that accept multipart file uploads.
 *
 * <p>
 * Controls implementing this interface can receive binary data from the React client via the
 * {@code /react-api/upload} endpoint. The {@link ReactServlet} dispatches incoming multipart
 * requests to the appropriate control based on the {@code controlId} parameter.
 * </p>
 */
public interface UploadHandler {

	/**
	 * Handles an incoming multipart upload.
	 *
	 * @param context
	 *        The display context.
	 * @param parts
	 *        The multipart parts from the request.
	 * @return The reply to the upload, a msgbuf message whose fields are written into the answer of
	 *         the upload request (e.g. the identifiers of the received files), <code>null</code> for
	 *         none, see {@link com.top_logic.layout.react.control.ReactCommandAnswer}.
	 * @throws RuntimeException
	 *         The failure of the upload, a {@link com.top_logic.util.error.TopLogicException} for a
	 *         failure the user can act on. It is shown in the window of the control. A
	 *         {@link com.top_logic.layout.react.dirty.ChannelVetoException} asks the user about the
	 *         unsaved changes it names.
	 */
	DataObject handleUpload(DisplayContext context, Collection<Part> parts);

	/**
	 * The maximum size in bytes of one file this control accepts, <code>0</code> if it accepts
	 * files of any size.
	 *
	 * <p>
	 * The {@link ReactServlet} refuses an upload holding a larger file before it reaches
	 * {@link #handleUpload(DisplayContext, Collection)}. The limit applies to each file on its own:
	 * several files uploaded at once each may have this size.
	 * </p>
	 *
	 * <p>
	 * By default the application-wide {@link UploadSupport#maxUploadSize() limit}. A control with a
	 * limit of its own reports the {@link UploadSupport#effectiveMaxUploadSize(long) smaller} of
	 * both and publishes it to its client under {@link UploadSupport#MAX_UPLOAD_SIZE}.
	 * </p>
	 */
	default long maxUploadSize() {
		return UploadSupport.maxUploadSize();
	}

	/**
	 * The arguments an upload to this control is recorded with, and which the headless interface
	 * takes for one.
	 *
	 * <p>
	 * A control reading text parts besides the files declares them as properties of a sub-interface.
	 * Text parts it does not declare are recorded as they are, see
	 * {@link UploadArguments#getParameters()}.
	 * </p>
	 *
	 * <p>
	 * Whether a control currently takes uploads from the headless interface, it tells by its
	 * {@link com.top_logic.layout.react.control.ScriptingControl#scriptingCommandState(String) state}
	 * of the command {@link UploadArguments#COMMAND_NAME}.
	 * </p>
	 */
	default Class<? extends UploadArguments> uploadArgumentsType() {
		return UploadArguments.class;
	}

	/**
	 * Translates the arguments of an upload that is about to be handled into the form a script
	 * records them in, which holds in every session.
	 *
	 * <p>
	 * The ids in {@link com.top_logic.layout.react.control.identity.DisplayedObjectId} properties are
	 * replaced by the recorder and need no translation here.
	 * </p>
	 *
	 * @param arguments
	 *        The arguments to record, modified in place.
	 */
	default void recordUpload(UploadArguments arguments) {
		// Recorded as transmitted.
	}

}
