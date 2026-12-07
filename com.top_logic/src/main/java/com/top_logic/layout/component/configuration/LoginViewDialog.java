/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */

package com.top_logic.layout.component.configuration;

import static com.top_logic.layout.form.template.model.Templates.*;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import com.top_logic.base.accesscontrol.Login;
import com.top_logic.base.accesscontrol.Login.AccountLockedException;
import com.top_logic.base.accesscontrol.Login.InMaintenanceModeException;
import com.top_logic.base.accesscontrol.Login.LoginHookFailedException;
import com.top_logic.base.accesscontrol.LoginFailuresModule;
import com.top_logic.base.accesscontrol.RetryDeniedException;
import com.top_logic.base.accesscontrol.SessionService;
import com.top_logic.base.administration.MaintenanceWindowManager;
import com.top_logic.base.security.util.Password;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.html.template.HTMLTemplateFragment;
import com.top_logic.html.template.TagTemplate;
import com.top_logic.knowledge.wrap.person.MfaRequirement;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.DisplayDimension;
import com.top_logic.layout.basic.Command;
import com.top_logic.layout.basic.CommandModel;
import com.top_logic.layout.form.model.FormContext;
import com.top_logic.layout.form.model.FormFactory;
import com.top_logic.layout.form.model.PasswordField;
import com.top_logic.layout.form.model.StringField;
import com.top_logic.layout.messagebox.AbstractTemplateDialog;
import com.top_logic.layout.messagebox.MessageBox;
import com.top_logic.layout.structure.DialogModel;
import com.top_logic.layout.toolbar.ToolBar;
import com.top_logic.mig.html.HTMLConstants;
import com.top_logic.mig.html.HTMLUtil;
import com.top_logic.mig.html.layout.MainLayout;
import com.top_logic.tool.boundsec.CommandHandlerFactory;
import com.top_logic.tool.boundsec.HandlerResult;
import com.top_logic.util.license.LicenseTool;

/**
 * Dialog to login a user.
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public class LoginViewDialog extends AbstractTemplateDialog {

	private static final String USERNAME_FIELD = "username";

	private static final String PASSWORD_FIELD = "password";

	/**
	 * Static configuration for {@link LoginViewDialog}.
	 */
	@Label("Login view configuration")
	public interface Config extends ConfigurationItem {

		/**
		 * The commands to display in the toolbar of the login dialog.
		 */
		List<PolymorphicConfiguration<? extends CommandModel>> getToolbarCommands();
	}

	/**
	 * Creates a new {@link LoginViewDialog} with default values.
	 */
	public LoginViewDialog() {
		this(I18NConstants.LOGIN, Icons.LOGIN_DIALOG_WIDTH.get(), Icons.LOGIN_DIALOG_HEIGHT.get());
	}

	/**
	 * Creates a new {@link LoginViewDialog}.
	 */
	public LoginViewDialog(DialogModel dialogModel) {
		super(dialogModel);
		initToolbarCommands();
	}

	/**
	 * Creates a new {@link LoginViewDialog}.
	 */
	public LoginViewDialog(ResKey dialogTitle, DisplayDimension width, DisplayDimension height) {
		super(dialogTitle, width, height);
		initToolbarCommands();
	}

	private void initToolbarCommands() {
		Config config = ApplicationConfig.getInstance().getConfig(Config.class);
		List<CommandModel> commands = TypedConfigUtil.createInstanceList(config.getToolbarCommands());
		if (commands.isEmpty()) {
			return;
		}
		DialogModel dialogModel = getDialogModel();
		ToolBar toolbar = dialogModel.getToolbar();
		toolbar.defineGroup(CommandHandlerFactory.ADDITIONAL_GROUP).addButtons(commands);
	}

	@Override
	protected TagTemplate getTemplate() {
		List<HTMLTemplateFragment> contents = new ArrayList<>();
		contents.add(css("loginDialog"));
		contents.add(htmlTemplate(this::writeMessage));
		contents.add(htmlTemplate(this::writeLogo));
		contents.add(loginTemplate());

		return div(contents);
	}

	private HTMLTemplateFragment loginTemplate() {
		List<HTMLTemplateFragment> contents = new ArrayList<>();
		contents.add(css("loginContainer"));
		contents.add(fieldBox(USERNAME_FIELD));
		contents.add(fieldBox(PASSWORD_FIELD));
		contents.add(htmlTemplate(this::writeLink));
		return div(contents);
	}

	private void writeLink(@SuppressWarnings("unused") DisplayContext context, TagWriter out) throws IOException {
		HTMLUtil.beginDiv(out, "tlLink");
		{
			HTMLUtil.beginA(out, "http://top-logic.com", "tlLink", HTMLConstants.BLANK_VALUE);
			{
				out.writeText("Powered by ");
				out.beginTag(HTMLConstants.EM);
				out.writeText(LicenseTool.productType());
				out.endTag(HTMLConstants.EM);
			}
			HTMLUtil.endA(out);
		}
		HTMLUtil.endDiv(out);
	}

	private void writeLogo(DisplayContext context, TagWriter out) throws IOException {
		HTMLUtil.beginDiv(out, "logodiv");
		com.top_logic.layout.Icons.APP_LOGO.write(context, out);

		if (!com.top_logic.layout.Icons.HIDE_APP_TITLE_ON_LOGIN_PAGE.get()) {
			out.beginTag(HTMLConstants.DIV);
			out.writeText(context.getResources().getString(com.top_logic.layout.I18NConstants.APPLICATION_TITLE));
			out.endTag(HTMLConstants.DIV);
		}
		HTMLUtil.endDiv(out);
	}

	private void writeMessage(DisplayContext context, TagWriter out) throws IOException {
		HTMLUtil.beginDiv(out, "messageContainer");
		{
			ResKey message;
			switch (MaintenanceWindowManager.getInstance().getMaintenanceModeState()) {
				case MaintenanceWindowManager.IN_MAINTENANCE_MODE:
					message = com.top_logic.base.administration.I18NConstants.IN_MAINTENANCE_MODE;
					break;
				case MaintenanceWindowManager.ABOUT_TO_ENTER_MAINTENANCE_MODE:
					message = com.top_logic.base.administration.I18NConstants.ABOUT_TO_ENTER_MAINTENANCE_MODE;
					break;
				default:
					message = null;
					break;
			}
			if (message != null) {
				out.beginTag(HTMLConstants.DIV);
				out.writeText(context.getResources().getString(message));
				out.endTag(HTMLConstants.DIV);
			}

		}
		HTMLUtil.endDiv(out);

	}
	@Override
	protected void fillFormContext(FormContext context) {
		StringField userField = FormFactory.newStringField(USERNAME_FIELD, FormFactory.MANDATORY,
			!FormFactory.IMMUTABLE, FormFactory.NO_CONSTRAINT);
		userField.setLabel(I18NConstants.LOGIN_DIALOG_USERNAME_FIELD);
		userField.setTransient(true);
		context.addMember(userField);
		PasswordField passwordField = FormFactory.newPasswordField(PASSWORD_FIELD, FormFactory.MANDATORY,
			!FormFactory.IMMUTABLE, FormFactory.NO_CONSTRAINT);
		passwordField.setLabel(I18NConstants.LOGIN_DIALOG_PASSWORD_FIELD);
		passwordField.setTransient(true);
		context.addMember(passwordField);
	}

	@Override
	protected void fillButtons(List<CommandModel> buttons) {
		buttons.add(MessageBox.button(I18NConstants.LOGIN, getApplyClosure()));
	}

	@Override
	public Command getApplyClosure() {
		return checkContextCommand()
			.andThen(this::doLogin);
	}

	private HandlerResult doLogin(DisplayContext context) {
		FormContext fc = getFormContext();
		StringField userField = (StringField) fc.getField(USERNAME_FIELD);
		PasswordField passwordField = (PasswordField) fc.getField(PASSWORD_FIELD);
		String userName = userField.getAsString();
		char[] decryptedPassword = passwordField.getDecryptedPassword().toCharArray();
		LoginFailuresModule<?> loginFailures = LoginFailuresModule.getInstance();
		String userKey = LoginFailuresModule.accountKey(userName, context.asRequest());

		try {
			boolean success;
			try {
				loginFailures.checkRetry(userKey, I18NConstants.ERROR_TOO_MANY_LOGIN_ATTEMPS__TIMEOUT);
				success = Login.getInstance().checkUserPassword(userName, decryptedPassword, context.asRequest(),
					context.asResponse());
			} catch (RetryDeniedException ex) {
				return loginDenied(userName, ex.getErrorKey());
			} catch (InMaintenanceModeException ex) {
				return loginRefused(Login.getMaintenanceMessage(userName));
			} catch (LoginHookFailedException ex) {
				return loginDenied(userName, ex.getErrorKey());
			} catch (AccountLockedException ex) {
				return loginRefused(ex.getReason());
			}

			if (!loginFailures.recordAttempt(userKey, success)) {
				return loginDenied(userName, ResKey.NONE);
			}
			Person user = Person.byName(userName);
			boolean withPasswordChange = !Login.isPasswordValidAndNotExpired(decryptedPassword, user);

			// The dialogs following the password check hold the account for a limited time only.
			LoginDeadline deadline = LoginDeadline.secondFactor();
			Password mfaSecret = user.getMFASecret();
			if (mfaSecret == null) {
				if (user.getMFARequirement() == MfaRequirement.REQUIRED) {
					Command loginAndReload = ctx -> loginAndReload(ctx, user, withPasswordChange, deadline);
					return EnableMultiFactorAuthenticationDialog.informMFARequired(context, user, Command.DO_NOTHING,
						loginAndReload, deadline);
				} else {
					return loginAndReload(context, user, withPasswordChange, deadline);
				}
			}

			Command loginAndReload = ctx -> loginAndReload(ctx, user, withPasswordChange, deadline);
			return new CheckOTPDialog(loginAndReload, user, mfaSecret).setDeadline(deadline).open(context);
		} finally {
			Arrays.fill(decryptedPassword, (char) 0);
		}
	}

	private HandlerResult loginAndReload(DisplayContext context, Person user, boolean withPasswordChange,
			LoginDeadline deadline) {
		if (!withPasswordChange) {
			return loginAndReload(context, user);
		}

		// Force password change
		Command loginAndReload = ctx -> loginAndReload(ctx, user);
		return new ChangePasswordDialog(user, loginAndReload).setDeadline(deadline).open(context);
	}

	private HandlerResult loginAndReload(DisplayContext context, Person user) {
		HandlerResult result = loginUserAndReload(context, user);
		if (!result.isSuccess()) {
			return result;
		}
		getDiscardClosure().executeCommand(context);
		return HandlerResult.DEFAULT_RESULT;
	}

	/**
	 * Logs in the given user in a new session and reloads the application.
	 *
	 * <p>
	 * Checks {@link Login#checkMayLogIn(Person) whether the user may log in} before the current
	 * (anonymous) session is ended: the dialogs that end in this login (e.g. the check of a second
	 * factor) can complete long after the authentication, so the account may have been locked or
	 * maintenance mode activated in between. A refused login keeps the current session.
	 * </p>
	 *
	 * @return {@link HandlerResult#DEFAULT_RESULT} after the login, or an error result with the
	 *         reason to show the user, if the user may not log in.
	 */
	public static HandlerResult loginUserAndReload(DisplayContext context, Person user) {
		String userName = user.getName();
		try {
			Login.getInstance().checkMayLogIn(user);
		} catch (InMaintenanceModeException ex) {
			return loginRefused(Login.getMaintenanceMessage(userName));
		} catch (AccountLockedException ex) {
			return loginRefused(ex.getReason());
		}

		HttpServletRequest request = context.asRequest();
		SessionService service = SessionService.getInstance();
		// Remove session for anonymous
		service.invalidateSession(request.getSession());
		service.loginUser(request, context.asResponse(), user);
		MainLayout.addFullReload(context);
		return HandlerResult.DEFAULT_RESULT;
	}

	/**
	 * Error result for a user who may not log in at all, e.g. because the account is locked or the
	 * system is in maintenance mode: the reason is the headline of the message, since it is all the
	 * user needs to know.
	 */
	private static HandlerResult loginRefused(ResKey reason) {
		HandlerResult error = HandlerResult.error(reason);
		error.setErrorTitle(reason);
		return error;
	}

	/**
	 * Error result for a failed authentication: the headline names the failed login, the given
	 * detail (if any) explains it.
	 */
	private static HandlerResult loginDenied(String user, ResKey detail) {
		ResKey message = com.top_logic.base.accesscontrol.I18NConstants.ERROR_AUTHENTICATE.fill(user);
		HandlerResult error;
		if (detail == ResKey.NONE) {
			error = HandlerResult.error(message);
		} else {
			error = HandlerResult.error(detail);
		}
		error.setErrorTitle(message);
		return error;
	}

}