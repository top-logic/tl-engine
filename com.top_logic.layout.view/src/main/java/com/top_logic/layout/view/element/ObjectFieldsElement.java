/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.element;

import java.util.List;
import java.util.stream.Collectors;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.TypeIcon;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.layout.react.control.IReactControl;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.view.ContainerElement;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.ChannelInputs;
import com.top_logic.layout.view.channel.InputFunction;
import com.top_logic.layout.view.channel.InputValues;
import com.top_logic.layout.view.channel.Inputs;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.form.ComputedObjectSource;
import com.top_logic.layout.view.form.FormModel;
import com.top_logic.layout.view.form.ObjectFieldsControl;
import com.top_logic.layout.view.form.ObjectFieldsSource;
import com.top_logic.layout.view.form.ReferencedObjectSource;

/**
 * {@link UIElement} displaying, within a {@link FormElement}, the fields of another object than the
 * form's one: of the object a single-valued reference of the form's object points to, or of a
 * computed object.
 *
 * <p>
 * The content is what a form contains: {@link FieldElement}s, {@link GroupElement}s and
 * {@link FieldsElement}s, whose fields display attributes of the other object instead of the
 * form's object. The other object is edited in the edit mode of the form, and stored by the
 * form's save together with the form's object. The fields take part in the grid of the form like
 * the fields of a {@link GroupElement} without heading.
 * </p>
 *
 * <p>
 * Example: the form on a person contact edits the login data of its account (the backward
 * reference {@code account}) in the same edit mode:
 * </p>
 *
 * <pre>
 * &lt;form input="selectedContact"&gt;
 *     &lt;field attribute="firstname"/&gt;
 *     &lt;field attribute="name"/&gt;
 *     &lt;object-fields attribute="account"&gt;
 *         &lt;field attribute="name"/&gt;
 *         &lt;field attribute="locale"/&gt;
 *     &lt;/object-fields&gt;
 * &lt;/form&gt;
 * </pre>
 *
 * <p>
 * Example: the form also edits an object it has no reference to:
 * </p>
 *
 * <pre>
 * &lt;form input="selection"&gt;
 *     &lt;field attribute="name"/&gt;
 *     &lt;object-fields object="`my.module#SETTINGS`"&gt;
 *         &lt;field attribute="icon"/&gt;
 *     &lt;/object-fields&gt;
 * &lt;/form&gt;
 * </pre>
 *
 * <p>
 * Without an object, nothing is displayed. The element follows the display mode of the reference, a
 * computed object is displayed if the user may read it, see {@link ObjectFieldsControl}.
 * </p>
 */
@InApp
public class ObjectFieldsElement extends ContainerElement {

	/**
	 * Configuration for {@link ObjectFieldsElement}.
	 */
	@TagName(Config.TAG_NAME)
	@TypeIcon("css:bi bi-box-arrow-in-down-right")
	public interface Config extends ContainerElement.Config, Inputs {

		/** Tag name of the element in a view configuration. */
		String TAG_NAME = "object-fields";

		/** Configuration name for {@link #getAttribute()}. */
		String ATTRIBUTE = "attribute";

		/** Configuration name for {@link #getObject()}. */
		String OBJECT = "object";

		/** Configuration name for {@link #getReadonly()}. */
		String READONLY = "readonly";

		@Override
		@ClassDefault(ObjectFieldsElement.class)
		Class<? extends UIElement> getImplementationClass();

		/**
		 * The name of the single-valued reference of the form's object pointing to the object whose
		 * fields are displayed.
		 *
		 * <p>
		 * Forward and backward references are supported. Either the reference or the
		 * {@link #getObject() object} is given.
		 * </p>
		 */
		@Name(ATTRIBUTE)
		@Nullable
		String getAttribute();

		/**
		 * TL-Script expression computing the object whose fields are displayed, for an object the
		 * form's object has no reference to.
		 *
		 * <p>
		 * The expression sees the values of the {@link #getInputs() inputs} as variables named after
		 * their channels, or by the name given with {@code as}. It yields a single object, or {@code null} to
		 * display nothing. The object is computed again when an input changes; the form asks before,
		 * if the fields hold unsaved changes.
		 * </p>
		 */
		@Name(OBJECT)
		PolymorphicConfiguration<? extends InputFunction> getObject();

		/**
		 * Whether the object is only displayed, also while the form is edited.
		 */
		@Name(READONLY)
		boolean getReadonly();
	}

	private final Config _config;

	/** Computes the object, {@code null} for the object of a reference. */
	private final InputFunction _object;

	/**
	 * Creates a new {@link ObjectFieldsElement} from configuration.
	 */
	@CalledByReflection
	public ObjectFieldsElement(InstantiationContext context, Config config) {
		super(context, config);
		_config = config;
		_object = context.getInstance(config.getObject());

		if ((config.getAttribute() == null) == (config.getObject() == null)) {
			context.error("An <" + Config.TAG_NAME + "> names its object either by a reference ('" + Config.ATTRIBUTE
				+ "') or by an expression ('" + Config.OBJECT + "'), exactly one of them is required.");
		}
		if (config.getObject() == null && !config.getInputs().isEmpty()) {
			context.error("The '" + Config.INPUTS + "' of an <" + Config.TAG_NAME + "> are read by its '" + Config.OBJECT
				+ "' expression only, which is missing.");
		}
	}

	@Override
	public IReactControl createControl(ViewContext context) {
		FormModel formModel = context.getFormModel();
		if (formModel == null) {
			throw new IllegalStateException(
				"ObjectFieldsElement must be nested inside a FormElement. No FormModel found in ViewContext.");
		}

		ObjectFieldsControl control = new ObjectFieldsControl(context, formModel, source(context),
			_config.getReadonly(), context.getModelScope());
		control.setCssClass(_config.getCssClass());

		ViewContext nestedContext = context.childContext("object-fields");
		nestedContext.setFormModel(control);
		List<ReactControl> children = createChildControls(nestedContext).stream()
			.map(child -> (ReactControl) child)
			.collect(Collectors.toList());
		control.setContent(children);
		return control;
	}

	private ObjectFieldsSource source(ViewContext context) {
		if (_object == null) {
			return new ReferencedObjectSource(_config.getAttribute());
		}
		List<ViewChannel> inputs = ChannelInputs.resolve(context, _config.getInputs());
		InputValues values = ChannelInputs.values(_config.getInputs(), inputs);
		return new ComputedObjectSource(inputs, () -> _object.compute(values));
	}
}
