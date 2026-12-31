/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import com.top_logic.base.context.TLSessionContext;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.basic.fragments.Fragments;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ErrorSink;
import com.top_logic.layout.react.control.TeardownScope;
import com.top_logic.layout.react.protocol.PageNavigationEvent;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.react.window.RegionalSettings;
import com.top_logic.util.TLContext;

/**
 * Displays every window of the current user in this session with the language, the country, whose
 * formats numbers and dates are written in, and the time zone stored on the account.
 *
 * <p>
 * Placed after the action storing these settings, outside its transaction. A window whose settings
 * have not changed stays as it is; every other one builds its page anew. A window holding unsaved
 * changes asks about them first, and a window showing a running job waits until the job has ended and
 * its message is closed. When the window of the action itself waits for a job, a notice says so.
 * </p>
 *
 * <p>
 * Without a changed setting, e.g. after storing the account of somebody else, the action has no
 * effect.
 * </p>
 *
 * @implNote See {@link ReactWindowRegistry#applyRegionalSettings(TLSessionContext, Person)}.
 */
@InApp
public class ApplyRegionalSettingsAction implements ViewAction {

	/**
	 * Configuration for {@link ApplyRegionalSettingsAction}.
	 */
	@TagName("apply-regional-settings")
	public interface Config extends PolymorphicConfiguration<ApplyRegionalSettingsAction> {

		@Override
		@ClassDefault(ApplyRegionalSettingsAction.class)
		Class<? extends ApplyRegionalSettingsAction> getImplementationClass();
	}

	/**
	 * Creates a new {@link ApplyRegionalSettingsAction} from configuration.
	 */
	@CalledByReflection
	public ApplyRegionalSettingsAction(InstantiationContext context, Config config) {
		// No configuration needed: the settings are those of the session's own account.
	}

	@Override
	public Object execute(ReactContext context, Object input) {
		Person account = TLContext.currentUser();
		if (account != null) {
			applyRegionalSettings(context, account);
		}
		return input;
	}

	/**
	 * Applies the stored settings of the given account to its windows in the current session.
	 *
	 * <p>
	 * A display whose context names no window of the session takes them as well: it is not among the
	 * windows of the registry, so its settings are set here, and its client is told to load the page.
	 * </p>
	 *
	 * <p>
	 * A window that fails to take the settings keeps neither the other ones nor the display of the
	 * context from taking them; the failure is thrown at the end.
	 * </p>
	 *
	 * @param context
	 *        The context of the window the settings were changed in.
	 */
	public static void applyRegionalSettings(ReactContext context, Person account) {
		ReactWindowRegistry registry = context.getWindowRegistry();
		TLContext current = TLContext.getContext();
		TLSessionContext session = current == null ? null : current.getSessionContext();
		if (registry == null || session == null) {
			return;
		}
		TeardownScope.run(() -> {
			registry.applyRegionalSettings(session, account);
			applyToDisplay(context, registry, current, RegionalSettings.of(session, account));
		});
	}

	/**
	 * Applies the settings to the display of the given context if it is no window of the registry, and
	 * otherwise says so if the window waits for a job.
	 */
	private static void applyToDisplay(ReactContext context, ReactWindowRegistry registry, TLContext current,
			RegionalSettings settings) {
		if (registry.getWindow(context.getWindowName()) == null) {
			if (!settings.equals(RegionalSettings.of(current))) {
				settings.applyTo(current);
				SSEUpdateQueue queue = context.getSSEQueue();
				if (queue != null) {
					queue.enqueue(PageNavigationEvent.create());
				}
			}
			return;
		}

		ErrorSink messages = context.getErrorSink();
		if (messages != null && registry.isRebuildHeld(context.getWindowName())) {
			messages.showInfo(Fragments.message(I18NConstants.NOTICE_SETTINGS_APPLIED_AFTER_JOB));
		}
	}

	/**
	 * Builds the pages of the windows anew.
	 */
	@Override
	public boolean changesViewState() {
		return true;
	}
}
