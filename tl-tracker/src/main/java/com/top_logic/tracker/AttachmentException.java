/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tracker;

import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.util.ResKey;
import com.top_logic.util.error.TopLogicException;

/**
 * The refusal of an {@link IssueTracker} to attach a file to an issue. The {@link #getReason()
 * reason} tells the caller whether another file may be accepted.
 *
 * <p>
 * The issue itself is unchanged. A failure that is not about the attachment, e.g. a tracker that
 * cannot be reached or an issue that does not exist, is another {@link TopLogicException}.
 * </p>
 *
 * @see IssueTracker#attach(int, BinaryData)
 */
public class AttachmentException extends TopLogicException {

	/**
	 * Why a tracker does not attach a file.
	 */
	public enum Reason {

		/**
		 * The tracker takes no attachments at all.
		 *
		 * @see IssueTracker#acceptsAttachments()
		 */
		NOT_SUPPORTED,

		/**
		 * The file is larger than the tracker accepts; a smaller one may be accepted.
		 */
		TOO_LARGE,

		/**
		 * The credentials of the connection may not attach files to the issue.
		 */
		PERMISSION_DENIED,

		/**
		 * The tracker does not accept this file for another reason, which the message names, e.g.
		 * its type.
		 */
		FILE_REFUSED,

		/**
		 * The tracker did not confirm that it attached the file, e.g. because it did not answer in time.
		 * The file may be attached nevertheless, which a look at the issue shows. With any other reason,
		 * the file is not attached.
		 */
		NOT_CONFIRMED;

	}

	private final Reason _reason;

	private AttachmentException(Reason reason, ResKey message) {
		super(message);
		_reason = reason;
	}

	/**
	 * Why the tracker does not attach the file.
	 */
	public Reason getReason() {
		return _reason;
	}

	/**
	 * The refusal of a tracker that takes no attachments.
	 *
	 * @param tracker
	 *        The {@link IssueTracker#name() name} of the tracker.
	 */
	public static AttachmentException notSupported(String tracker) {
		return new AttachmentException(Reason.NOT_SUPPORTED,
			I18NConstants.ERROR_ATTACHMENTS_NOT_SUPPORTED__PLACE.fill(tracker));
	}

	/**
	 * The refusal of a file that is larger than the tracker accepts.
	 *
	 * @param tracker
	 *        The {@link IssueTracker#name() name} of the tracker.
	 * @param file
	 *        The name of the file.
	 */
	public static AttachmentException tooLarge(String tracker, String file) {
		return new AttachmentException(Reason.TOO_LARGE,
			I18NConstants.ERROR_ATTACHMENT_TOO_LARGE__PLACE_FILE.fill(tracker, file));
	}

	/**
	 * The refusal of a file the credentials of the connection may not attach.
	 *
	 * @param tracker
	 *        The {@link IssueTracker#name() name} of the tracker.
	 * @param file
	 *        The name of the file.
	 */
	public static AttachmentException permissionDenied(String tracker, String file) {
		return new AttachmentException(Reason.PERMISSION_DENIED,
			I18NConstants.ERROR_ATTACHMENT_PERMISSION_DENIED__PLACE_FILE.fill(tracker, file));
	}

	/**
	 * The refusal of a file for a reason only the tracker knows.
	 *
	 * @param tracker
	 *        The {@link IssueTracker#name() name} of the tracker.
	 * @param file
	 *        The name of the file.
	 * @param problem
	 *        What the tracker answered.
	 */
	public static AttachmentException fileRefused(String tracker, String file, String problem) {
		return new AttachmentException(Reason.FILE_REFUSED,
			I18NConstants.ERROR_ATTACHMENT_REFUSED__PLACE_FILE_PROBLEM.fill(tracker, file, problem));
	}

	/**
	 * The error of a tracker that did not tell whether it attached the file.
	 *
	 * @param tracker
	 *        The {@link IssueTracker#name() name} of the tracker.
	 * @param file
	 *        The name of the file.
	 * @param problem
	 *        What happened instead: a text or a {@link ResKey}.
	 */
	public static AttachmentException notConfirmed(String tracker, String file, Object problem) {
		return new AttachmentException(Reason.NOT_CONFIRMED,
			I18NConstants.ERROR_ATTACHMENT_NOT_CONFIRMED__PLACE_FILE_PROBLEM.fill(tracker, file, problem));
	}

}
