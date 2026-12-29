/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.feedback;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import test.com.top_logic.tracker.InMemoryTracker;

import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.tracker.AttachmentException;
import com.top_logic.tracker.IssueAttachment;
import com.top_logic.tracker.TrackerConnectionSettings;
import com.top_logic.tracker.TrackerProvider;
import com.top_logic.tracker.TrackerProviderType;

/**
 * A kind of issue tracker in memory, whose one tracker the test reads and prepares.
 */
public class FeedbackTrackerType extends AbstractConfiguredInstance<FeedbackTrackerType.Config>
		implements TrackerProviderType {

	/**
	 * Configuration of {@link FeedbackTrackerType}.
	 */
	public interface Config extends TrackerProviderType.Config<FeedbackTrackerType> {

		/**
		 * See {@link TrackerProviderType#usesUser()}.
		 */
		@Name("uses-user")
		boolean getUsesUser();

	}

	/** Name of the type that authenticates with a token. */
	static final String NAME = "memory";

	/** Name of the type that authenticates with user name and password. */
	static final String NAME_WITH_USER = "memory-user";

	/** The place of the tracker. */
	static final String PLACE = "app";

	/**
	 * The {@link InMemoryTracker} that can leave open whether it attached a file.
	 */
	static final class Tracker extends InMemoryTracker {

		private final Set<String> _unconfirmed = new HashSet<>();

		private int _uploads;

		Tracker(String url) {
			super(url, PLACE);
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

	private static Tracker _tracker;

	/**
	 * Creates a {@link FeedbackTrackerType} from configuration.
	 */
	public FeedbackTrackerType(InstantiationContext context, Config config) {
		super(context, config);
	}

	/** Starts with an empty tracker. */
	static Tracker reset() {
		_tracker = new Tracker("https://issues.test/");
		return _tracker;
	}

	@Override
	public String getName() {
		return getConfig().getName();
	}

	@Override
	public boolean usesUser() {
		return getConfig().getUsesUser();
	}

	@Override
	public TrackerProvider createProvider(TrackerConnectionSettings settings) {
		return new TrackerProvider() {
			@Override
			public String url() {
				return settings.url();
			}

			@Override
			public List<String> places() {
				return List.of(PLACE);
			}

			@Override
			public InMemoryTracker tracker(String place) {
				return _tracker;
			}
		};
	}

}
