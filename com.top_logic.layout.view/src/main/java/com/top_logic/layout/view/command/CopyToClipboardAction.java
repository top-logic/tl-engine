/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.Logger;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.BooleanDefault;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.protocol.CopyTextEvent;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.view.channel.NamedInputs;
import com.top_logic.layout.view.table.AbstractColumnDeclaration;

/**
 * {@link ViewAction} that copies a text to the clipboard of the user, e.g. the e-mail address of
 * the contact the user selected.
 *
 * <p>
 * The value to copy is computed by a TL-Script over the arguments of the chain, or is the value the
 * action processes. It is copied as plain text: a text as it is, with its white space and line
 * breaks, an internationalized text in the language of the user, and any other value as its label.
 * A collection is copied as the labels of its elements, separated by a comma and a space. A chain
 * that computes no value or an empty text copies nothing and goes on.
 * </p>
 *
 * <p>
 * Example: a menu entry copying the e-mail address of the selected contact:
 * </p>
 *
 * <pre>
 * &lt;generic-command inputs="selection as contact" placement="CONTEXT_MENU"&gt;
 *   &lt;executability&gt;
 *     &lt;null-input-disabled/&gt;
 *   &lt;/executability&gt;
 *   &lt;copy-to-clipboard expr="$contact.get(`demo:Contact#email`)"/&gt;
 * &lt;/generic-command&gt;
 * </pre>
 *
 * <p>
 * A browser permits copying only shortly after an action of the user, so the action belongs to a
 * command the user triggers - a button, a menu entry, the activation of a row - and runs before
 * anything that takes long. A text the browser refuses to copy is offered to the user in a dialog
 * with a button copying it.
 * </p>
 *
 * @implNote Sends a {@link CopyTextEvent} through {@link SSEUpdateQueue#copyText(String, boolean)}.
 */
@InApp
public class CopyToClipboardAction extends ArgumentsViewAction {

	/**
	 * Configuration for {@link CopyToClipboardAction}.
	 */
	@TagName("copy-to-clipboard")
	public interface Config
			extends PolymorphicConfiguration<CopyToClipboardAction>, NamedInputs, WithValueArgument {

		/** Configuration name for {@link #getExpr()}. */
		String EXPR = "expr";

		/** Configuration name for {@link #getConfirm()}. */
		String CONFIRM = "confirm";

		@Override
		@ClassDefault(CopyToClipboardAction.class)
		Class<? extends CopyToClipboardAction> getImplementationClass();

		/**
		 * TL-Script computing the value to copy.
		 *
		 * <p>
		 * Uses the arguments of the chain and the values of the {@link #getInputs() inputs} as
		 * variables named after them, without declaring them. A text is copied as it is, any other
		 * value as its label, a collection as the labels of its elements separated by a comma and a
		 * space. When unset, the value this action processes is copied. Where there is no value or
		 * an empty text, nothing is copied.
		 * </p>
		 */
		@Name(EXPR)
		@Label("Value to copy")
		PolymorphicConfiguration<? extends ActionFunction> getExpr();

		/**
		 * Whether the user is told that the text was copied.
		 *
		 * <p>
		 * A text the browser refuses to copy is offered to the user in a dialog in any case.
		 * </p>
		 */
		@Name(CONFIRM)
		@Label("Confirm copy")
		@BooleanDefault(true)
		boolean getConfirm();
	}

	private final ActionScript _expr;

	private final boolean _confirm;

	/**
	 * Creates a new {@link CopyToClipboardAction} from configuration.
	 */
	@CalledByReflection
	public CopyToClipboardAction(InstantiationContext context, Config config) {
		this(config.getExpr() == null ? null
			: ActionScript.of(context.getInstance(config.getExpr()), config.getInputs()),
			config.getConfirm());
	}

	/**
	 * Creates a {@link CopyToClipboardAction}.
	 *
	 * @param expr
	 *        Computes the value to copy, {@code null} to copy the value the action processes.
	 * @param confirm
	 *        Whether the user is told that the text was copied.
	 */
	public CopyToClipboardAction(ActionScript expr, boolean confirm) {
		_expr = expr;
		_confirm = confirm;
	}

	@Override
	public void execute(ReactContext context, ActionArguments arguments, Continuation continuation) {
		Object input = arguments.value();
		String text = AbstractColumnDeclaration.tooltipText(_expr == null ? input : _expr.execute(context, arguments));
		if (text != null && !text.isEmpty()) {
			SSEUpdateQueue queue = context.getSSEQueue();
			if (queue == null) {
				// A chain running headless has no browser holding a clipboard.
				Logger.info("No window to copy a text in.", CopyToClipboardAction.class);
			} else {
				queue.copyText(text, _confirm);
			}
		}
		continuation.resume(input);
	}

	/**
	 * Changes the clipboard of the user, and tells the user so.
	 */
	@Override
	public boolean changesViewState() {
		return true;
	}
}
