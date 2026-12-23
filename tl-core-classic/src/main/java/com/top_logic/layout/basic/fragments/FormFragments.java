/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.basic.fragments;

import static com.top_logic.layout.basic.fragments.Fragments.*;

import java.io.IOException;

import com.top_logic.base.services.simpleajax.HTMLFragment;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.layout.Control;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.form.FormContainer;
import com.top_logic.layout.form.FormMember;
import com.top_logic.layout.form.model.FormGroup;
import com.top_logic.layout.form.model.VisibilityModel;
import com.top_logic.layout.form.template.ControlProvider;
import com.top_logic.layout.form.template.DefaultFormFieldControlProvider;
import com.top_logic.layout.form.template.FormTemplateConstants;

/**
 * Factory for {@link HTMLFragment}s displaying {@link FormMember}s.
 *
 * @see Fragments
 */
public class FormFragments {

	/**
	 * The name of the currently rendered {@link FormMember} in the member template of a
	 * {@link #foreach(FormContainer, Tag)} fragment.
	 */
	public static final String CURRENT_MEMBER = ".";

	/**
	 * A conditional display.
	 * 
	 * <p>
	 * The given display tag is only rendered, if the {@link VisibilityModel} is visible. In
	 * invisible state, only the top-level tag without any attributes is rendered as handle for
	 * content replacement, if the model becomes visible later.
	 * </p>
	 * 
	 * @param model
	 *        The {@link VisibilityModel} that controls the display state.
	 * @param display
	 *        The content that is conditionally displayed.
	 * @return A display that dynamically changes its visibility.
	 */
	public static Control conditional(VisibilityModel model, Tag display) {
		return new ConditionalDisplayControl(model, display);
	}

	/**
	 * Display the label of the given field.
	 * 
	 * @param field
	 *        The {@link FormMember} whose label should be displayed.
	 * @return A {@link Control} displaying the label.
	 * 
	 * @see #labelWithColon(ControlProvider, FormMember)
	 */
	public static Control label(FormMember field) {
		return label(DefaultFormFieldControlProvider.INSTANCE, field);
	}

	/**
	 * Display the label of the given field.
	 * 
	 * @param cp
	 *        An externally specified {@link ControlProvider}.
	 * @param field
	 *        The {@link FormMember} whose label should be displayed.
	 * @return A {@link Control} displaying the label.
	 * 
	 * @see #labelWithColon(ControlProvider, FormMember)
	 */
	public static Control label(ControlProvider cp, FormMember field) {
		return view(cp, field, FormTemplateConstants.STYLE_LABEL_VALUE);
	}

	/**
	 * Display the label of the given field appending a colon.
	 * 
	 * @param field
	 *        The {@link FormMember} whose label should be displayed.
	 * @return A {@link Control} displaying the label.
	 * 
	 * @see #labelWithColon(ControlProvider, FormMember)
	 */
	public static Control labelWithColon(FormMember field) {
		return labelWithColon(DefaultFormFieldControlProvider.INSTANCE, field);
	}

	/**
	 * Display the label of the given field appending a colon.
	 * 
	 * @param cp
	 *        An externally specified {@link ControlProvider}.
	 * @param field
	 *        The {@link FormMember} whose label should be displayed.
	 * @return A {@link Control} displaying the label.
	 * 
	 * @see #labelWithColon(ControlProvider, FormMember)
	 */
	public static Control labelWithColon(ControlProvider cp, FormMember field) {
		return cp.createControl(field, FormTemplateConstants.STYLE_LABEL_WITH_COLON_VALUE);
	}

	/**
	 * Display the input aspect of the given field.
	 * 
	 * @param field
	 *        The {@link FormMember} whose label should be displayed.
	 * @return A {@link Control} displaying the label.
	 * 
	 * @see #valueWithError(ControlProvider, FormMember)
	 */
	public static Control value(FormMember field) {
		return value(DefaultFormFieldControlProvider.INSTANCE, field);
	}

	/**
	 * Display the input aspect of the given field.
	 * 
	 * @param cp
	 *        An externally specified {@link ControlProvider}.
	 * @param field
	 *        The {@link FormMember} whose label should be displayed.
	 * @return A {@link Control} displaying the label.
	 * 
	 * @see #valueWithError(ControlProvider, FormMember)
	 */
	public static Control value(ControlProvider cp, FormMember field) {
		return view(cp, field, null);
	}

	/**
	 * Display the error aspect of the given field.
	 * 
	 * @param field
	 *        The {@link FormMember} whose label should be displayed.
	 * @return A {@link Control} displaying the label.
	 * 
	 * @see #value(ControlProvider, FormMember)
	 */
	public static Control error(FormMember field) {
		return error(DefaultFormFieldControlProvider.INSTANCE, field);
	}

	/**
	 * Display the error aspect of the given field.
	 * 
	 * @param cp
	 *        An externally specified {@link ControlProvider}.
	 * @param field
	 *        The {@link FormMember} whose label should be displayed.
	 * @return A {@link Control} displaying the label.
	 * 
	 * @see #value(ControlProvider, FormMember)
	 */
	public static Control error(ControlProvider cp, FormMember field) {
		return view(cp, field, FormTemplateConstants.STYLE_ERROR_VALUE);
	}

	/**
	 * Displays the given aspect of the given member.
	 * 
	 * @param member
	 *        The {@link FormMember} whose label should be displayed.
	 * @param style
	 *        The aspect to display, see {@link FormTemplateConstants#STYLE_LABEL_VALUE}.
	 * @return A {@link Control} displaying the requested aspect.
	 * 
	 * @see #view(ControlProvider, FormMember, String)
	 */
	public static Control view(FormMember member, String style) {
		return view(DefaultFormFieldControlProvider.INSTANCE, member, style);
	}

	/**
	 * Displays the given aspect of the given member using the given {@link ControlProvider}.
	 * 
	 * @param cp
	 *        The {@link ControlProvider} to use.
	 * @param member
	 *        The {@link FormMember} whose label should be displayed.
	 * @param style
	 *        The aspect to display, see {@link FormTemplateConstants#STYLE_LABEL_VALUE}.
	 * @return A {@link Control} displaying the requested aspect.
	 * 
	 * @see #view(ControlProvider, FormMember, String)
	 */
	public static Control view(ControlProvider cp, FormMember member, String style) {
		return cp.createControl(member, style);
	}

	/**
	 * Display the value of the given field with the error display appended.
	 * 
	 * @param field
	 *        The {@link FormMember} whose label should be displayed.
	 * @return A {@link Control} displaying the label.
	 * 
	 * @see #value(ControlProvider, FormMember)
	 */
	public static Control valueWithError(FormMember field) {
		return valueWithError(DefaultFormFieldControlProvider.INSTANCE, field);
	}

	/**
	 * Display the value of the given field with the error display appended.
	 * 
	 * @param cp
	 *        An externally specified {@link ControlProvider}.
	 * @param field
	 *        The {@link FormMember} whose label should be displayed.
	 * @return A {@link Control} displaying the label.
	 * 
	 * @see #value(ControlProvider, FormMember)
	 */
	public static Control valueWithError(ControlProvider cp, FormMember field) {
		return conditional(field, span(value(cp, field), error(cp, field)));
	}

	/**
	 * Display the value of the given field with the error display prepended.
	 * 
	 * @param field
	 *        The {@link FormMember} whose label should be displayed.
	 * @return A {@link Control} displaying the label.
	 * 
	 * @see #valueWithError(ControlProvider, FormMember)
	 */
	public static Control errorWithValue(FormMember field) {
		return errorWithValue(DefaultFormFieldControlProvider.INSTANCE, field);
	}

	/**
	 * Display the value of the given field with the error display prepended.
	 * 
	 * @param cp
	 *        An externally specified {@link ControlProvider}.
	 * @param field
	 *        The {@link FormMember} whose label should be displayed.
	 * @return A {@link Control} displaying the label.
	 * 
	 * @see #valueWithError(ControlProvider, FormMember)
	 */
	public static Control errorWithValue(ControlProvider cp, FormMember field) {
		return conditional(field, span(error(cp, field), value(cp, field)));
	}

	/**
	 * Creates a {@link ForeachControl}.
	 * 
	 * @param container
	 *        The {@link FormContainer} to display.
	 * @param content
	 *        The root tag rendered for displaying the whole container.
	 */
	public static Control foreach(FormContainer container, Tag content) {
		return new ForeachControl(container, content);
	}

	/**
	 * Expands the given {@link Tag} for each member of the {@link FormContainer} currently iterated
	 * through in an enclosing {@link #foreach(FormContainer, Tag)}.
	 * 
	 * @param content
	 *        The {@link Tag} to render for each iterated {@link FormMember}.
	 */
	public static HTMLFragment loop(Tag content) {
		return loop(null, content);
	}

	/**
	 * Expands the given {@link Tag} for each member of the {@link FormContainer} currently iterated
	 * through in an enclosing {@link #foreach(FormContainer, Tag)}.
	 * 
	 * @param bindingName
	 *        The name to bind each member to. If the member is bound to the name <code>x</code>,
	 *        the reference <code>$x</code> can be used as first part of the relative name given in
	 *        an enclosing {@link #refValue(String)} fragment. This results in resolving this
	 *        reference relatively to the iterated member.
	 * @param content
	 *        The {@link Tag} to render for each iterated {@link FormMember}.
	 */
	public static HTMLFragment loop(String bindingName, Tag content) {
		return new ForeachControl.Loop(bindingName, content);
	}

	/**
	 * Renders each member of the {@link FormContainer} currently iterated through in an enclosing
	 * {@link #foreach(FormContainer, Tag)}.
	 * 
	 * @param renderer
	 *        The {@link ContainerRenderer} to use for implementing the iteration.
	 */
	public static HTMLFragment loop(ContainerRenderer renderer) {
		return loop(null, renderer);
	}

	/**
	 * Renders each member of the {@link FormContainer} currently iterated through in an enclosing
	 * {@link #foreach(FormContainer, Tag)}.
	 * 
	 * @param bindingName
	 *        The name to bind each member to. If the member is bound to the name <code>x</code>,
	 *        the reference <code>$x</code> can be used as first part of the relative name given in
	 *        an enclosing {@link #refValue(String)} fragment. This results in resolving this
	 *        reference relatively to the iterated member.
	 * @param renderer
	 *        The {@link ContainerRenderer} to use for implementing the iteration.
	 */
	public static HTMLFragment loop(String bindingName, final ContainerRenderer renderer) {
		return new ForeachControl.AbstractLoop(bindingName) {
			@Override
			protected ContainerRenderer renderer() {
				return renderer;
			}
		};
	}

	/**
	 * Changes the scope (the current member) to the member with the given name.
	 * 
	 * <p>
	 * This fragment is to be used within the member template of a
	 * {@link #foreach(FormContainer, Tag)} fragment.
	 * </p>
	 * 
	 * @param fieldName
	 *        Relative name of the {@link FormMember} to be used as {@link #CURRENT_MEMBER current
	 *        member} in the contents of this scope fragment. See
	 *        {@link FormGroup#getMemberByRelativeName(FormMember, String)}.
	 * @param content
	 *        The content to be rendered in the changed scope.
	 * @return A member template fragment.
	 */
	public static HTMLFragment refScope(String fieldName, HTMLFragment... content) {
		return new ForeachControl.Scope(fieldName, content);
	}

	/**
	 * Renders the label of the {@link #CURRENT_MEMBER current member}.
	 * 
	 * <p>
	 * This fragment is to be used within the member template of a
	 * {@link #foreach(FormContainer, Tag)} fragment.
	 * </p>
	 * 
	 * @return A member template fragment.
	 */
	public static HTMLFragment refLabel() {
		return refLabel(CURRENT_MEMBER);
	}

	/**
	 * Renders the label of the member referenced by the given name relative to the
	 * {@link #CURRENT_MEMBER current member}.
	 * 
	 * <p>
	 * This fragment is to be used within the member template of a
	 * {@link #foreach(FormContainer, Tag)} fragment.
	 * </p>
	 * 
	 * @param fieldName
	 *        The name relative to the {@link #CURRENT_MEMBER current member} in a
	 *        {@link #foreach(FormContainer, Tag) foreach} fragment. See
	 *        {@link FormGroup#getMemberByRelativeName(FormMember, String)}.
	 * @return A member template fragment.
	 */
	public static HTMLFragment refLabel(String fieldName) {
		return refView(fieldName, FormTemplateConstants.STYLE_LABEL_VALUE);
	}

	/**
	 * Renders the value of the {@link #CURRENT_MEMBER current member}.
	 * 
	 * <p>
	 * This fragment is to be used within the member template of a
	 * {@link #foreach(FormContainer, Tag)} fragment.
	 * </p>
	 * 
	 * @return A member template fragment.
	 */
	public static HTMLFragment refValue() {
		return refValue(CURRENT_MEMBER);
	}

	/**
	 * Renders the value of the {@link #CURRENT_MEMBER current member} using the given
	 * {@link ControlProvider}.
	 * 
	 * <p>
	 * This fragment is to be used within the member template of a
	 * {@link #foreach(FormContainer, Tag)} fragment.
	 * </p>
	 * 
	 * @param cp
	 *        The {@link ControlProvider} to use for creating the view.
	 * @return A member template fragment.
	 */
	public static HTMLFragment refValue(ControlProvider cp) {
		return refValue(CURRENT_MEMBER, cp);
	}

	/**
	 * Renders the value of the member referenced by the given name relative to the
	 * {@link #CURRENT_MEMBER current member}.
	 * 
	 * <p>
	 * This fragment is to be used within the member template of a
	 * {@link #foreach(FormContainer, Tag)} fragment.
	 * </p>
	 * 
	 * @param fieldName
	 *        The name relative to the {@link #CURRENT_MEMBER current member} in a
	 *        {@link #foreach(FormContainer, Tag) foreach} fragment. See
	 *        {@link FormGroup#getMemberByRelativeName(FormMember, String)}.
	 * @return A member template fragment.
	 */
	public static HTMLFragment refValue(String fieldName) {
		return refView(fieldName, null);
	}

	/**
	 * Renders the value of the member referenced by the given name relative to the
	 * {@link #CURRENT_MEMBER current member} using the given {@link ControlProvider}.
	 * 
	 * <p>
	 * This fragment is to be used within the member template of a
	 * {@link #foreach(FormContainer, Tag)} fragment.
	 * </p>
	 * 
	 * @param fieldName
	 *        The name relative to the {@link #CURRENT_MEMBER current member} in a
	 *        {@link #foreach(FormContainer, Tag) foreach} fragment. See
	 *        {@link FormGroup#getMemberByRelativeName(FormMember, String)}.
	 * @param cp
	 *        The {@link ControlProvider} to use for creating the view.
	 * @return A member template fragment.
	 */
	public static HTMLFragment refValue(String fieldName, ControlProvider cp) {
		return refView(fieldName, cp, null);
	}

	/**
	 * Renders the error of the {@link #CURRENT_MEMBER current member}.
	 * 
	 * <p>
	 * This fragment is to be used within the member template of a
	 * {@link #foreach(FormContainer, Tag)} fragment.
	 * </p>
	 * 
	 * @return A member template fragment.
	 */
	public static HTMLFragment refError() {
		return refError(CURRENT_MEMBER);
	}

	/**
	 * Renders the error of the member referenced by the given name relative to the
	 * {@link #CURRENT_MEMBER current member}.
	 * 
	 * <p>
	 * This fragment is to be used within the member template of a
	 * {@link #foreach(FormContainer, Tag)} fragment.
	 * </p>
	 * 
	 * @param fieldName
	 *        The name relative to the {@link #CURRENT_MEMBER current member} in a
	 *        {@link #foreach(FormContainer, Tag) foreach} fragment. See
	 *        {@link FormGroup#getMemberByRelativeName(FormMember, String)}.
	 * @return A member template fragment.
	 */
	public static HTMLFragment refError(String fieldName) {
		return refView(fieldName, FormTemplateConstants.STYLE_ERROR_VALUE);
	}

	/**
	 * Renders the given aspect of the member referenced by the given name relative to the
	 * {@link #CURRENT_MEMBER current member}.
	 * 
	 * <p>
	 * This fragment is to be used within the member template of a
	 * {@link #foreach(FormContainer, Tag)} fragment.
	 * </p>
	 * 
	 * @param fieldName
	 *        The name relative to the {@link #CURRENT_MEMBER current member} in a
	 *        {@link #foreach(FormContainer, Tag) foreach} fragment. See
	 *        {@link FormGroup#getMemberByRelativeName(FormMember, String)}.
	 * @param style
	 *        The aspect to render, see {@link FormTemplateConstants#STYLE_LABEL_VALUE}.
	 * @return A member template fragment.
	 */
	public static HTMLFragment refView(String fieldName, String style) {
		return refView(fieldName, DefaultFormFieldControlProvider.INSTANCE, style);
	}

	/**
	 * Renders the given aspect of the member referenced by the given name relative to the
	 * {@link #CURRENT_MEMBER current member}.
	 * 
	 * <p>
	 * This fragment is to be used within the member template of a
	 * {@link #foreach(FormContainer, Tag)} fragment.
	 * </p>
	 * 
	 * @param fieldName
	 *        The name relative to the {@link #CURRENT_MEMBER current member} in a
	 *        {@link #foreach(FormContainer, Tag) foreach} fragment. See
	 *        {@link FormGroup#getMemberByRelativeName(FormMember, String)}.
	 * @param cp
	 *        The {@link ControlProvider} to use.
	 * @param style
	 *        The aspect to render, see {@link FormTemplateConstants#STYLE_LABEL_VALUE}.
	 * @return A member template fragment.
	 */
	public static HTMLFragment refView(String fieldName, final ControlProvider cp, final String style) {
		return new ForeachControl.ReferenceRenderer(fieldName) {
			@Override
			public void write(DisplayContext context, TagWriter out, FormMember member) throws IOException {
				view(cp, member, style).write(context, out);
			}
		};
	}

	/**
	 * Expands a nested foreach template for the {@link #CURRENT_MEMBER current member}.
	 * 
	 * <p>
	 * This fragment is to be used within the member template of a
	 * {@link #foreach(FormContainer, Tag)} fragment.
	 * </p>
	 * 
	 * @param fieldName
	 *        The name relative to the {@link #CURRENT_MEMBER current member} in a
	 *        {@link #foreach(FormContainer, Tag) foreach} fragment. See
	 *        {@link FormGroup#getMemberByRelativeName(FormMember, String)}.
	 * @param content
	 *        See {@link #foreach(FormContainer, Tag)}
	 * @return A member template fragment.
	 */
	public static HTMLFragment refForeach(String fieldName, final Tag content) {
		return new ForeachControl.ReferenceRenderer(fieldName) {
			@Override
			public void write(DisplayContext context, TagWriter out, FormMember member) throws IOException {
				foreach((FormContainer) member, content).write(context, out);
			}
		};
	}

	/**
	 * Uses a custom {@link MemberRenderer} for rendering the {@link #CURRENT_MEMBER current member}
	 * .
	 * 
	 * <p>
	 * This fragment is to be used within the member template of a
	 * {@link #foreach(FormContainer, Tag)} fragment.
	 * </p>
	 * 
	 * @param fieldName
	 *        The name relative to the {@link #CURRENT_MEMBER current member} in a
	 *        {@link #foreach(FormContainer, Tag) foreach} fragment. See
	 *        {@link FormGroup#getMemberByRelativeName(FormMember, String)}.
	 * @param renderer
	 *        The {@link MemberRenderer} to apply the the referenced member.
	 * @return A member template fragment.
	 */
	public static HTMLFragment ref(String fieldName, final MemberRenderer renderer) {
		return new ForeachControl.ReferenceRenderer(fieldName) {
			@Override
			public void write(DisplayContext context, TagWriter out, FormMember member) throws IOException {
				renderer.write(context, out, member);
			}
		};
	}

}
