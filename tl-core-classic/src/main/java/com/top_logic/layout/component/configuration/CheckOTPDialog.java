/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */

package com.top_logic.layout.component.configuration;

import static com.top_logic.layout.form.template.model.Templates.*;

import java.util.List;
import java.util.function.Function;

import com.top_logic.base.accesscontrol.FailedLoginMetric;
import com.top_logic.base.accesscontrol.LoginFailuresModule;
import com.top_logic.base.accesscontrol.RetryDeniedException;
import com.top_logic.base.security.util.Password;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.basic.util.ResKey;
import com.top_logic.event.infoservice.InfoService;
import com.top_logic.html.template.TagTemplate;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.DisplayDimension;
import com.top_logic.layout.DisplayUnit;
import com.top_logic.layout.WindowScope;
import com.top_logic.layout.basic.Command;
import com.top_logic.layout.basic.CommandModel;
import com.top_logic.layout.form.model.FormContext;
import com.top_logic.layout.form.model.FormFactory;
import com.top_logic.layout.form.model.StringField;
import com.top_logic.layout.messagebox.AbstractTemplateDialog;
import com.top_logic.layout.messagebox.MessageBox;
import com.top_logic.layout.messagebox.MessageBox.ButtonType;
import com.top_logic.layout.structure.DialogModel;
import com.top_logic.layout.toolbar.ToolBar;
import com.top_logic.layout.toolbar.ToolBarGroup;
import com.top_logic.tool.boundsec.CommandHandlerFactory;
import com.top_logic.tool.boundsec.HandlerResult;
import com.top_logic.util.TLContext;

/**
 * A dialog to check a one time password.
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public class CheckOTPDialog extends AbstractTemplateDialog {

	static final String OTP_FIELD = "otp";

	/**
	 * Static configuration for {@link CheckOTPDialog}.
	 * 
	 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
	 */
	public static interface Config extends ConfigurationItem {

		/**
		 * The commands to display in the toolbar of the dialog.
		 */
		List<PolymorphicConfiguration<? extends Function<? super Person, ? extends CommandModel>>> getToolbarCommands();

	}

	private final Command _continuation;

	private final Person _account;

	private final Password _secret;

	private final LoginFailuresModule<?> _loginFailures = LoginFailuresModule.getInstance();

	private LoginDeadline _deadline = LoginDeadline.NONE;

	/**
	 * Whether the {@link Config#getToolbarCommands() configured toolbar commands} are still to be
	 * added when the dialog opens.
	 */
	private boolean _addToolbarCommands = true;

	/**
	 * Creates a new {@link CheckOTPDialog}.
	 */
	public CheckOTPDialog(Command continuation, Person account, Password secret) {
		this(continuation, account, secret, I18NConstants.CHECK_OTP_DIALOG_TITLE,
			DisplayDimension.dim(500, DisplayUnit.PIXEL),
			DisplayDimension.dim(300, DisplayUnit.PIXEL));
	}

	/**
	 * Creates a new {@link CheckOTPDialog}.
	 */
	public CheckOTPDialog(Command continuation, Person account, Password secret, ResKey dialogTitle,
			DisplayDimension width,
			DisplayDimension height) {
		super(dialogTitle, width, height);
		_continuation = continuation;
		_account = account;
		_secret = secret;
	}

	/**
	 * Creates a new {@link CheckOTPDialog}.
	 */
	public CheckOTPDialog(Command continuation, Person account, Password secret, DialogModel dialogModel) {
		super(dialogModel);
		_continuation = continuation;
		_account = account;
		_secret = secret;
	}

	/**
	 * Sets the time by which the login this dialog confirms must be completed.
	 *
	 * <p>
	 * A code confirmed after the deadline is refused with its
	 * {@link LoginDeadline#getExpiredMessage() expired message}, and the dialog closes, so that the
	 * user starts anew. Without a deadline - when the dialog confirms the set-up of a second factor
	 * by a user logged in - the dialog does not expire.
	 * </p>
	 *
	 * @return This dialog, for opening it.
	 */
	public CheckOTPDialog setDeadline(LoginDeadline deadline) {
		_deadline = deadline;
		return this;
	}

	/**
	 * Opens the dialog without the {@link Config#getToolbarCommands() configured toolbar commands}.
	 *
	 * <p>
	 * The commands offer other ways to prove the account, e.g. resetting the second factor with a
	 * code mailed to the account. A dialog that confirms the second factor in addition to such a
	 * proof - e.g. in the reset of a forgotten password, which the mailed code has already started -
	 * must not offer them: otherwise the mailbox alone would replace both factors.
	 * </p>
	 *
	 * @return This dialog, for opening it.
	 */
	public CheckOTPDialog withoutToolbarCommands() {
		_addToolbarCommands = false;
		return this;
	}

	@Override
	public HandlerResult open(WindowScope windowScope) {
		if (_addToolbarCommands) {
			_addToolbarCommands = false;
			initToolbarCommands();
		}
		return super.open(windowScope);
	}

	private void initToolbarCommands() {
		Config config = ApplicationConfig.getInstance().getConfig(Config.class);
		List<Function<? super Person, ? extends CommandModel>> commands =
			TypedConfigUtil.createInstanceList(config.getToolbarCommands());
		if (commands.isEmpty()) {
			return;
		}
		DialogModel dialogModel = getDialogModel();
		ToolBar toolbar = dialogModel.getToolbar();
		ToolBarGroup toolbarGroup = toolbar.defineGroup(CommandHandlerFactory.ADDITIONAL_GROUP);
		commands.stream().map(fun -> fun.apply(_account)).forEach(toolbarGroup::addButton);
	}

	@Override
	protected TagTemplate getTemplate() {
		return div(resource(I18NConstants.CHECK_OTP_FIELD_MESSAGE), fieldBox(OTP_FIELD));
	}

	@Override
	protected void fillFormContext(FormContext context) {
		StringField otpField =
			FormFactory.newStringField(OTP_FIELD, null, FormFactory.MANDATORY, !FormFactory.IMMUTABLE,
			FormFactory.NO_CONSTRAINT);
		otpField.setLabel(I18NConstants.CHECK_OTP_FIELD_LABEL);
		context.addMember(otpField);
	}

	@Override
	public Command getApplyClosure() {
		return checkContextCommand()
			.andThen(ctx -> LoginDialogDeadline.check(_deadline, ctx, getDiscardClosure(), _account))
			.andThen(this::checkOTP);
	}

	private HandlerResult checkOTP(DisplayContext context) {
		StringField field = (StringField) getFormContext().getField(OTP_FIELD);
		String code = field.getAsString();

		boolean successful = false;
		try {
			successful = _loginFailures.attempt(LoginFailuresModule.secretKey(_secret),
				I18NConstants.CHECK_OTP_TOO_MANY_ATTEMPTS__TIMEOUT, () -> isValidCode(code));
		} catch (RetryDeniedException ex) {
			InfoService.showError(ex.getErrorKey());
			return HandlerResult.DEFAULT_RESULT;
		} finally {
			// In a logged-in window, the dialog confirms the set-up of a second factor.
			if (!successful && TLContext.isAnonymous()) {
				FailedLoginMetric.SECOND_FACTOR.count();
			}
		}
		if (successful) {
			return getDiscardClosure().andThen(_continuation).executeCommand(context);
		}
		InfoService.showError(I18NConstants.INVALID_OTP);
		return HandlerResult.DEFAULT_RESULT;
	}

	@Override
	protected void fillButtons(List<CommandModel> buttons) {
		buttons.add(MessageBox.button(ButtonType.OK, getApplyClosure()));
	}

	private boolean isValidCode(String code) {
		return TotpVerifier.getInstance().verify(_account, _secret, code);
	}

}

