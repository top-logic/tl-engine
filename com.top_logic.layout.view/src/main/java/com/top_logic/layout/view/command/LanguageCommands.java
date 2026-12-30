/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.top_logic.base.context.TLSessionContext;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.SubSessionContext;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.button.CommandModel;
import com.top_logic.layout.react.control.button.SimpleCommandModel;
import com.top_logic.layout.react.control.overlay.DialogManager;
import com.top_logic.layout.react.control.overlay.DirtyConfirmDialogControl;
import com.top_logic.layout.react.dirty.StateHandler;
import com.top_logic.layout.react.protocol.PageNavigationEvent;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.react.window.WindowEntry;
import com.top_logic.layout.view.RenderedView;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.util.LanguageFlags;
import com.top_logic.util.Resources;
import com.top_logic.util.TLContext;

/**
 * One command per language the application supports, each switching the current user to that
 * language.
 *
 * <p>
 * The set follows the supported locales of {@link ResourcesModule}, and an entry is labelled with
 * the language's own name in that language - "Deutsch", "English" - which is what a reader looking
 * for their language recognises, and needs no translation of its own. The entry for the language
 * currently in effect is marked as the active one, the way {@link ThemeCommands} marks the theme in
 * force; it stays executable and selecting it does nothing.
 * </p>
 *
 * <p>
 * Nothing is offered while the session is anonymous: the choice is stored on the account, and an
 * anonymous session has none to store it on. A single supported language likewise yields no
 * entries.
 * </p>
 *
 * @implNote Unlike a theme, a language cannot be applied to the running page: labels are resolved
 *           on the server, so everything already rendered carries the old language. The switch
 *           therefore builds the pages of the user's windows anew, see
 *           {@link #applyLanguage(ReactContext, Locale)}.
 */
@InApp
public class LanguageCommands implements ViewCommandSource {

	/**
	 * Configuration for {@link LanguageCommands}.
	 */
	@TagName("language-commands")
	public interface Config extends ViewCommandSource.Config<LanguageCommands> {

		@Override
		@ClassDefault(LanguageCommands.class)
		Class<? extends LanguageCommands> getImplementationClass();
	}

	private final ResKey _label;

	/**
	 * Creates a new {@link LanguageCommands} from configuration.
	 */
	@CalledByReflection
	public LanguageCommands(InstantiationContext context, Config config) {
		ResKey label = config.getLabel();
		_label = label == null ? I18NConstants.LANGUAGE_GROUP : label;
	}

	@Override
	public ResKey getLabel() {
		return _label;
	}

	@Override
	public List<CommandModel> getCommands(ViewContext context) {
		List<Locale> supported = ResourcesModule.getInstance().getSupportedLocales();
		if (supported.size() < 2 || TLContext.isAnonymous()) {
			// Nothing to switch to, or nobody to remember the choice for. An anonymous session has
			// an account like any other - the anonymous one - so the session state is what decides,
			// the same predicate the executability rules use.
			return List.of();
		}

		List<CommandModel> result = new ArrayList<>();
		for (Locale locale : supported) {
			result.add(SimpleCommandModel
				.create(locale.toString(), locale.getDisplayLanguage(locale),
					ctx -> applyLanguage(ctx, locale))
				.setImage(LanguageFlags.getInstance().getFlag(locale))
				// Read on every display, since the models outlive a switch.
				.setActive(() -> isActive(locale)));
		}
		return result;
	}

	/**
	 * Whether the given language is the one the current window displays its page in.
	 *
	 * <p>
	 * This is not necessarily the one of the account: a window holding unsaved changes keeps its
	 * language until the user has decided about them, and another session of the user keeps its own.
	 * </p>
	 */
	private static boolean isActive(Locale locale) {
		return isSameLanguage(locale, Resources.getCurrentLocale());
	}

	private static boolean isSameLanguage(Locale locale, Locale other) {
		return other != null && other.getLanguage().equals(locale.getLanguage());
	}

	/**
	 * Stores the given language as the current user's preference and applies it to every window of
	 * the session the user works in, see
	 * {@link ReactWindowRegistry#updateLanguage(TLSessionContext, Person)}.
	 *
	 * <p>
	 * Activating the language the account already has does nothing in a window displaying it: there
	 * is neither a change to write nor a page whose labels would come back different.
	 * </p>
	 *
	 * <p>
	 * The language replaces the whole display of a window. Where the current one holds unsaved changes
	 * ({@link RenderedView#unsavedChanges(SubSessionContext, DialogManager)}), the user is asked
	 * about them first, and nothing changes before they answered: the language is switched once
	 * they saved or discarded the changes, and stays as it is when they cancel. Another window with
	 * unsaved changes asks about its own ones, and keeps its language until the user has answered.
	 * </p>
	 *
	 * @param context
	 *        The context whose update queue carries the reload to the browser.
	 * @param locale
	 *        The language to activate.
	 */
	public static void applyLanguage(ReactContext context, Locale locale) {
		Person account = TLContext.currentUser();
		if (account == null) {
			return;
		}
		if (isActive(locale) && isSameLanguage(locale, account.getLanguage())) {
			return;
		}

		DialogManager dialogs = context.getDialogManager();
		List<StateHandler> unsaved =
			RenderedView.unsavedChanges(ThreadContextManager.getSubSession(), dialogs);
		if (!unsaved.isEmpty() && dialogs != null) {
			DirtyConfirmDialogControl.openDialog(context, dialogs, unsaved,
				() -> switchLanguage(context, account, locale), null);
			return;
		}
		switchLanguage(context, account, locale);
	}

	private static void switchLanguage(ReactContext context, Person account, Locale locale) {
		try (Transaction tx = account.tKnowledgeBase()
			.beginTransaction(I18NConstants.CHANGED_LANGUAGE__USER.fill(account.getName()))) {
			account.setLanguage(locale);
			tx.commit();
		}

		// A window renders in the locale it was entered with, so each one has to be told as well.
		TLContext current = TLContext.getContext();
		ReactWindowRegistry registry = context.getWindowRegistry();
		TLSessionContext session = current == null ? null : current.getSessionContext();
		if (registry != null && session != null) {
			registry.updateLanguage(session, account);
		}

		WindowEntry window = registry == null ? null : registry.getWindow(context.getWindowName());
		if (window != null && window.isRebuildRequested()) {
			return;
		}
		// A display embedded in a page that is no window of the session itself, or that goes with its
		// opener.
		if (current != null) {
			current.setCurrentLocale(Resources.findBestLocale(account));
		}
		SSEUpdateQueue queue = context.getSSEQueue();
		if (queue != null) {
			queue.enqueue(PageNavigationEvent.create());
		}
	}
}
