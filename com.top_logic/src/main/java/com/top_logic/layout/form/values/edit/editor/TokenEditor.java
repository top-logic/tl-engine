/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */

package com.top_logic.layout.form.values.edit.editor;

import static com.top_logic.layout.form.template.model.Templates.*;

import java.lang.annotation.Annotation;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;

import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.customization.AnnotationCustomizations;
import com.top_logic.basic.credential.EnvironmentSecretSource;
import com.top_logic.basic.credential.NamedSecretSource;
import com.top_logic.basic.credential.SecretPhase;
import com.top_logic.basic.credential.SecretSource;
import com.top_logic.basic.credential.SecretSourceFormat;
import com.top_logic.basic.credential.SecretStoreService;
import com.top_logic.basic.encryption.SecureRandomService;
import com.top_logic.basic.exception.I18NRuntimeException;
import com.top_logic.basic.listener.EventType.Bubble;
import com.top_logic.basic.util.ResKey;
import com.top_logic.html.template.TagTemplate;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.DisplayDimension;
import com.top_logic.layout.DisplayUnit;
import com.top_logic.layout.basic.Command;
import com.top_logic.layout.basic.CommandModel;
import com.top_logic.layout.form.FormConstants;
import com.top_logic.layout.form.FormContainer;
import com.top_logic.layout.form.FormField;
import com.top_logic.layout.form.FormMember;
import com.top_logic.layout.form.ImmutablePropertyListener;
import com.top_logic.layout.form.ValueListener;
import com.top_logic.layout.form.model.CommandField;
import com.top_logic.layout.form.model.FormContext;
import com.top_logic.layout.form.model.FormFactory;
import com.top_logic.layout.form.model.FormGroup;
import com.top_logic.layout.form.model.StringField;
import com.top_logic.layout.form.values.Fields;
import com.top_logic.layout.form.values.edit.EditorFactory;
import com.top_logic.layout.form.values.edit.ValueModel;
import com.top_logic.layout.form.values.edit.annotation.PropertyEditor;
import com.top_logic.layout.messagebox.AbstractTemplateDialog;
import com.top_logic.layout.messagebox.MessageBox;
import com.top_logic.layout.messagebox.MessageBox.ButtonType;
import com.top_logic.layout.structure.DialogModel;
import com.top_logic.tool.boundsec.HandlerResult;

/**
 * {@link Editor} for a property holding a {@link SecretSource} whose secret the application itself
 * defines, e.g. the key a client must present to an API of the application.
 *
 * <p>
 * The property is declared with the {@link SecretSourceFormat}:
 * </p>
 *
 * <pre>
 * &#64;Format(SecretSourceFormat.class)
 * &#64;PropertyEditor(TokenEditor.class)
 * PolymorphicConfiguration&lt;? extends SecretSource&gt; getApiKey();
 * </pre>
 *
 * <p>
 * The editor displays the choice of the source with its reference fields, e.g. the name of an
 * {@link EnvironmentSecretSource environment variable}. For a {@link NamedSecretSource}, the
 * default, it adds a command beside the {@link NamedSecretSource.Config#getName() name} of the
 * secret that generates a random token, writes it to the
 * {@link SecretStoreService#getWritableStore() writable store} of the installation under that name
 * and shows it once in a dialog. The configuration holds only the name of the secret, never the
 * token.
 * </p>
 *
 * <p>
 * The command is disabled, with the reason as tooltip, while no name is entered or while the
 * {@link SecretStoreService} {@link SecretStoreService#canStore(String, SecretPhase) cannot store} a secret with
 * the name, e.g. because the installation has no writable store or an override of the service
 * delivers the secret.
 * </p>
 *
 * <p>
 * An optional property is cleared by choosing no source. This removes the reference only: the
 * stored secret stays in the store, because another configuration may name the same secret.
 * </p>
 *
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public class TokenEditor implements Editor {

	/**
	 * Name of the command generating and storing a new token.
	 */
	public static final String GENERATE_COMMAND = "opener";

	@Override
	public FormMember createUI(EditorFactory editorFactory, FormContainer container, ValueModel model) {
		PropertyDescriptor property = model.getProperty();
		if (SecretSourceFormat.isSecretSource(property)) {
			EditorFactory sourceFactory = editorFactory.copy();
			sourceFactory.setCustomizations(new SecretNameCustomizations(editorFactory));
			return sourceFactory.itemEditor().createUI(sourceFactory, container, model);
		}
		if (isSecretName(property)) {
			return createNameUI(editorFactory, container, model);
		}
		throw new IllegalArgumentException(
			"A token editor edits a property holding a secret source, not '" + property + "'.");
	}

	private FormMember createNameUI(EditorFactory editorFactory, FormContainer container, ValueModel model) {
		FormGroup group = Fields.group(container, Fields.normalizeFieldName(model.getProperty().getPropertyName()));

		FormField nameField = (FormField) ValueEditor.INSTANCE.createUI(editorFactory, group, model);
		CommandField generateCommand = addGenerateCommand(group, nameField);

		template(group, horizontalBox(
			span(css(FormConstants.FLEXIBLE_CSS_CLASS),
				member(nameField)),
			span(css(FormConstants.FIXED_RIGHT_CSS_CLASS),
				member(generateCommand),
				error(nameField))));
		return group;
	}

	/**
	 * Creates the command that generates a new token and stores it under the name entered in the
	 * given field.
	 *
	 * <p>
	 * The command is only visible when the name field is not immutable, and only executable when
	 * a secret with the entered name can be stored.
	 * </p>
	 */
	private CommandField addGenerateCommand(FormGroup group, FormField nameField) {
		CommandField generateCommand = new CommandField(GENERATE_COMMAND) {

			@Override
			public HandlerResult executeCommand(DisplayContext context) {
				String name = secretName(nameField);
				ResKey problem = storeProblem(name);
				if (problem != null) {
					return HandlerResult.error(problem);
				}
				return createStoreDialog(name).open(context);
			}
		};
		group.addMember(generateCommand);
		generateCommand.setImage(Icons.UPDATE_TOKEN);
		generateCommand.setLabel(I18NConstants.UPDATE_TOKEN_DIALOG_TITLE);

		nameField.addListener(FormMember.IMMUTABLE_PROPERTY, new ImmutablePropertyListener() {

			@Override
			public Bubble handleImmutableChanged(FormMember sender, Boolean oldValue, Boolean newValue) {
				generateCommand.setVisible(!newValue.booleanValue());
				return Bubble.BUBBLE;
			}
		});
		generateCommand.setVisible(!nameField.isImmutable());

		ValueListener executability = new ValueListener() {
			@Override
			public void valueChanged(FormField field, Object oldValue, Object newValue) {
				ResKey problem = storeProblem(secretName(field));
				if (problem == null) {
					generateCommand.setExecutable();
				} else {
					generateCommand.setNotExecutable(problem);
				}
			}
		};
		executability.valueChanged(nameField, null, nameField.getValue());
		nameField.addValueListener(executability);

		return generateCommand;
	}

	/**
	 * Creates the dialog displaying a newly generated token that stores the token under the given
	 * name in the {@link SecretStoreService#getWritableStore() writable store} of the installation
	 * when accepted.
	 *
	 * @param name
	 *        The name of the secret.
	 */
	public static DisplayTokenDialog createStoreDialog(String name) {
		DisplayDimension width = DisplayDimension.dim(600, DisplayUnit.PIXEL);
		DisplayDimension height = DisplayDimension.dim(250, DisplayUnit.PIXEL);
		return new DisplayTokenDialog(I18NConstants.UPDATE_TOKEN_DIALOG_TITLE, width, height,
			I18NConstants.STORE_TOKEN_DIALOG_MESSAGE__NAME.fill(name),
			token -> SecretStoreService.storeSecret(name, token, SecretPhase.RUNTIME));
	}

	private static String secretName(FormField nameField) {
		Object value = nameField.getValue();
		return StringServices.isEmpty(value) ? null : (String) value;
	}

	/**
	 * The reason why no token can be stored under the given name.
	 *
	 * @return The reason, <code>null</code> if a token can be stored.
	 */
	private static ResKey storeProblem(String name) {
		if (StringServices.isEmpty(name)) {
			return I18NConstants.TOKEN_NAME_MISSING;
		}
		return SecretStoreService.storeSecretProblem(name, SecretPhase.RUNTIME);
	}

	/**
	 * Whether the given property is the {@link NamedSecretSource.Config#getName() name} of a
	 * {@link NamedSecretSource}.
	 */
	static boolean isSecretName(PropertyDescriptor property) {
		return NamedSecretSource.Config.NAME.equals(property.getPropertyName())
			&& NamedSecretSource.Config.class.isAssignableFrom(property.getDescriptor().getConfigurationInterface());
	}

	/**
	 * Dialog displaying a newly generated secure token.
	 *
	 * <p>
	 * The dialog presents a token generated with the {@link SecureRandomService}. The user may
	 * replace it, e.g. with a token an existing client already uses. Accepting the dialog hands
	 * the token to the consumer given at construction; cancelling it discards the token.
	 * </p>
	 *
	 * <p>
	 * An {@link I18NRuntimeException} of the consumer is reported as error and keeps the dialog
	 * open.
	 * </p>
	 */
	public static class DisplayTokenDialog extends AbstractTemplateDialog {

		/**
		 * Name of the field displaying the token.
		 */
		public static final String TOKEN_FIELD = "token";

		private Supplier<String> _tokenGenerator = SecureRandomService.getInstance()::getRandomString;

		private final ResKey _message;

		private Consumer<? super String> _out;

		/**
		 * Creates a new {@link DisplayTokenDialog}.
		 *
		 * @param dialogTitle
		 *        The title to display in the dialog header.
		 * @param width
		 *        The width of the dialog window.
		 * @param height
		 *        The height of the dialog window.
		 * @param message
		 *        The message displayed above the token, telling what happens with it.
		 * @param out
		 *        Consumer that receives the generated token when the user accepts the dialog. Must
		 *        not be <code>null</code>.
		 * @throws NullPointerException
		 *         if the consumer is <code>null</code>.
		 */
		public DisplayTokenDialog(ResKey dialogTitle, DisplayDimension width, DisplayDimension height,
				ResKey message, Consumer<? super String> out) {
			super(dialogTitle, width, height);
			_message = message;
			setTokenConsumer(out);
		}

		/**
		 * Creates a new {@link DisplayTokenDialog}.
		 *
		 * @param dialogModel
		 *        The dialog model defining the dialog's appearance and behavior.
		 * @param message
		 *        The message displayed above the token, telling what happens with it.
		 * @param out
		 *        Consumer that receives the generated token when the user accepts the dialog. Must
		 *        not be <code>null</code>.
		 * @throws NullPointerException
		 *         if the consumer is <code>null</code>.
		 */
		public DisplayTokenDialog(DialogModel dialogModel, ResKey message, Consumer<? super String> out) {
			super(dialogModel);
			_message = message;
			setTokenConsumer(out);
		}

		/**
		 * Sets the consumer that receives the generated token.
		 *
		 * @param out
		 *        The consumer to call when the user accepts the dialog. Must not be
		 *        <code>null</code>.
		 * @throws NullPointerException
		 *         if the consumer is <code>null</code>.
		 */
		public void setTokenConsumer(Consumer<? super String> out) {
			_out = Objects.requireNonNull(out, "Token consumer must not be null.");
		}

		@Override
		protected TagTemplate getTemplate() {
			return div(
				resource(_message),
				fieldBox(TOKEN_FIELD));
		}

		@Override
		protected void fillFormContext(FormContext context) {
			StringField tokenField = FormFactory.newStringField(TOKEN_FIELD);
			tokenField.setLabel(I18NConstants.UPDATE_TOKEN_DIALOG_TOKEN_FIELD_LABEL);
			tokenField.setMandatory(true);
			tokenField.initializeField(_tokenGenerator.get());
			context.addMember(tokenField);
		}

		@Override
		protected void fillButtons(List<CommandModel> buttons) {
			buttons.add(MessageBox.button(ButtonType.OK, getApplyClosure()));
			addCancel(buttons);
		}

		@Override
		public Command getApplyClosure() {
			return closeDialogAfter(checkContextCommand().andThen(dc -> {
				String token = ((StringField) getFormContext().getField(TOKEN_FIELD)).getAsString();
				try {
					_out.accept(token);
				} catch (I18NRuntimeException ex) {
					return HandlerResult.error(ex.getErrorKey());
				}
				return HandlerResult.DEFAULT_RESULT;
			}));
		}

	}

	/**
	 * {@link AnnotationCustomizations} for the configuration of a {@link SecretSource} edited by a
	 * {@link TokenEditor}.
	 *
	 * <p>
	 * Edits the {@link NamedSecretSource.Config#getName() name} of a {@link NamedSecretSource} with
	 * a {@link TokenEditor}, which adds the command generating the token.
	 * </p>
	 */
	private static final class SecretNameCustomizations implements AnnotationCustomizations {

		/**
		 * Name of the property {@link PropertyEditor#value()} of the created annotation.
		 */
		private static final String VALUE_ATTRIBUTE = "value";

		private final AnnotationCustomizations _base;

		SecretNameCustomizations(AnnotationCustomizations base) {
			_base = base;
		}

		@Override
		public <T extends Annotation> T getAnnotation(ConfigurationDescriptor configType, Class<T> annotationType) {
			return _base.getAnnotation(configType, annotationType);
		}

		@Override
		public <T extends Annotation> T getAnnotation(Class<?> type, Class<T> annotationType) {
			return _base.getAnnotation(type, annotationType);
		}

		@Override
		public <T extends Annotation> T getAnnotation(PropertyDescriptor property, Class<T> annotationType) {
			T result = _base.getAnnotation(property, annotationType);
			if (result != null) {
				return result;
			}
			if (annotationType == PropertyEditor.class && isSecretName(property)) {
				PropertyEditor editor = TypedConfiguration.newAnnotationItem(PropertyEditor.class);
				TypedConfiguration.updateValue(editor, VALUE_ATTRIBUTE, TokenEditor.class);
				return annotationType.cast(editor);
			}
			return null;
		}

	}

}
