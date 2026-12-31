/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.feedback;

import java.util.HashSet;
import java.util.Set;

import test.com.top_logic.tracker.InMemoryTracker;
import test.com.top_logic.tracker.FixedTrackerType;

import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.tracker.AttachmentException;
import com.top_logic.tracker.IssueAttachment;

/**
 * The {@link InMemoryTracker} that can leave open whether it attached a file.
 */
final class FeedbackTracker extends InMemoryTracker {

	/** Name of the type that authenticates with a token. */
	static final String NAME = "memory";

	/** Name of the type that authenticates with user name and password. */
	static final String NAME_WITH_USER = "memory-user";

	/** Name of the type that needs no credentials. */
	static final String NAME_WITHOUT_CREDENTIALS = "memory-open";

	/** The place of the tracker. */
	static final String PLACE = "app";

	private final Set<String> _unconfirmed = new HashSet<>();

	private int _uploads;

	private FeedbackTracker() {
		super("https://issues.test/", PLACE);
	}

	/** Starts with an empty tracker. */
	static FeedbackTracker reset() {
		FeedbackTracker result = new FeedbackTracker();
		FixedTrackerType.use(result);
		return result;
	}

	/** Attaches the file of the given name without confirming it. */
	void leaveOpen(String name) {
		_unconfirmed.add(name);
	}

	/** How often a file was sent. */
	int uploads() {
		return _uploads;
	}

	@Override
	public synchronized IssueAttachment attach(int number, BinaryData file) {
		_uploads++;
		IssueAttachment result = super.attach(number, file);
		if (_unconfirmed.contains(file.getName())) {
			throw AttachmentException.notConfirmed(name(), file.getName(), "No answer in time.");
		}
		return result;
	}

}
