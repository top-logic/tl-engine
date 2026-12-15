/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.security.passkey.view;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.DisplayDimension;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.button.ButtonAppearance;
import com.top_logic.layout.react.control.button.MessageButtons;
import com.top_logic.layout.react.control.common.ReactTextControl;
import com.top_logic.layout.react.control.layout.ReactInsetControl;
import com.top_logic.layout.react.control.layout.ReactStackControl;
import com.top_logic.layout.react.control.overlay.DialogHandle;
import com.top_logic.layout.react.control.overlay.DialogManager;
import com.top_logic.layout.react.control.overlay.DialogResult;
import com.top_logic.layout.react.control.overlay.ReactWindowControl;
import com.top_logic.layout.react.control.webauthn.ReactWebAuthnControl;
import com.top_logic.layout.view.login.AbstractIdentityFactor;
import com.top_logic.layout.view.login.IdentityFactor;
import com.top_logic.layout.view.login.VerifyIdentityAction;
import com.top_logic.security.passkey.PasskeyService;
import com.top_logic.util.Resources;

/**
 * {@link IdentityFactor} confirming the identity of the user of a session with a passkey of the
 * session's account.
 *
 * <p>
 * Offered when passkeys are {@link PasskeyService#isAvailable() set up} and the account
 * {@link PasskeyService#isEnrolled(Person) has a passkey}, whatever the
 * {@link PasskeyService#getUsage() usage} of the passkeys. The confirmation is a dialog running the
 * passkey ceremony of the passkey login for the account, which the browser starts as soon as the
 * dialog is shown; the authenticator must verify its user, and only a passkey of the account is
 * accepted.
 * </p>
 *
 * @see VerifyIdentityAction
 * @see PasskeyAuthentication#identityConfirmation(BiConsumer)
 */
public class PasskeyIdentityFactor extends AbstractIdentityFactor<PasskeyIdentityFactor.Config<?>> {

	/**
	 * Configuration of a {@link PasskeyIdentityFactor}.
	 */
	public interface Config<I extends PasskeyIdentityFactor> extends IdentityFactor.Config<I> {

		@Override
		@ClassDefault(PasskeyIdentityFactor.class)
		Class<? extends I> getImplementationClass();
	}

	/** Width of the dialog. */
	private static final DisplayDimension WIDTH = DisplayDimension.px(380);

	/**
	 * Creates a {@link PasskeyIdentityFactor} from configuration.
	 */
	@CalledByReflection
	public PasskeyIdentityFactor(InstantiationContext context, Config<?> config) {
		super(context, config);
	}

	@Override
	public boolean isOffered(Person account) {
		PasskeyService service = PasskeyService.getInstance();
		return service.isAvailable() && service.isEnrolled(account);
	}

	/**
	 * Opens the dialog running the passkey ceremony for the given account.
	 *
	 * <p>
	 * A refused passkey - one of another account, one whose authenticator did not verify its user -
	 * is reported in the window and leaves the dialog open for another attempt. Leaving the dialog
	 * reports a cancel; a passkey answered after that confirms nothing.
	 * </p>
	 */
	@Override
	public void confirm(ReactContext context, Person account, Runnable onConfirmed, Runnable onCancel) {
		DialogManager dialogManager = context.getDialogManager();
		if (dialogManager == null) {
			onCancel.run();
			return;
		}

		// One-shot guard so exactly one outcome is reported: the dismissal the confirmation causes
		// is not a cancel, and a ceremony answered after the dialog was left is not a confirmation.
		AtomicBoolean settled = new AtomicBoolean();
		DialogHandle[] handle = { null };

		PasskeyAuthentication ceremony = createCeremony((ctx, confirmed) -> {
			if (!account.equals(confirmed)) {
				// The service accepts no passkey of another account; nothing but the account itself
				// confirms it.
				return;
			}
			if (!settled.compareAndSet(false, true)) {
				return;
			}
			handle[0].close(DialogResult.ok(null));
			onConfirmed.run();
		});

		Resources resources = Resources.getInstance();
		ReactWebAuthnControl control = ceremony.createControl(context, resources.getString(getLabel()), true);
		control.setImage(getIcon());
		control.setAppearance(ButtonAppearance.PRIMARY);
		ceremony.offer(account);

		ReactWindowControl window = new ReactWindowControl(context,
			resources.getString(I18NConstants.IDENTITY_CONFIRMATION_TITLE), WIDTH,
			() -> dialogManager.closeTopDialog(DialogResult.cancelled()));
		// A message and one button have one size; nothing here is worth resizing.
		window.setResizable(false);
		// The window body is flush by design ("content owns its inset").
		window.setChild(new ReactInsetControl(context, new ReactStackControl(context, List.of(
			new ReactTextControl(context, resources.getString(I18NConstants.IDENTITY_CONFIRMATION_MESSAGE)),
			control))));
		window.setActions(List.of(MessageButtons.cancel(context, ctx -> {
			dialogManager.closeTopDialog(DialogResult.cancelled());
		})));

		handle[0] = dialogManager.openDialog(false, window, result -> {
			if (settled.compareAndSet(false, true)) {
				onCancel.run();
			}
		});
	}

	/**
	 * The ceremony confirming the account in the dialog.
	 *
	 * @param onConfirmed
	 *        Receives the account a passkey has confirmed.
	 * @return A ceremony of {@link PasskeyAuthentication#identityConfirmation(BiConsumer)}.
	 */
	protected PasskeyAuthentication createCeremony(BiConsumer<ReactContext, Person> onConfirmed) {
		return PasskeyAuthentication.identityConfirmation(onConfirmed);
	}

}
