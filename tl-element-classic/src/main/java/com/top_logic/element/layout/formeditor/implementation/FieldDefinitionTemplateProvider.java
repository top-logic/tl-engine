/*
 * SPDX-FileCopyrightText: 2019 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.layout.formeditor.implementation;

import static com.top_logic.layout.DisplayDimension.*;
import static com.top_logic.layout.form.template.model.Templates.*;

import com.top_logic.base.services.simpleajax.HTMLFragment;
import com.top_logic.basic.UnreachableAssertion;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.util.ResKey;
import com.top_logic.element.layout.formeditor.FormEditorUtil;
import com.top_logic.element.layout.formeditor.definition.FieldDefinition;
import com.top_logic.element.meta.AttributeOperations;
import com.top_logic.element.meta.AttributeUpdate;
import com.top_logic.element.meta.SimpleEditContext;
import com.top_logic.element.meta.form.AttributeFormContext;
import com.top_logic.element.meta.form.AttributeFormFactory;
import com.top_logic.element.meta.form.EditContext;
import com.top_logic.element.meta.form.FieldModeObserver;
import com.top_logic.element.meta.form.FieldProviders;
import com.top_logic.element.meta.form.overlay.TLFormObject;
import com.top_logic.html.template.HTMLTemplateFragment;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.layout.DisplayDimension;
import com.top_logic.layout.DisplayUnit;
import com.top_logic.layout.ImageProvider;
import com.top_logic.layout.basic.ErrorFragmentGenerator;
import com.top_logic.layout.form.FormContainer;
import com.top_logic.layout.form.FormMember;
import com.top_logic.layout.form.boxes.reactive_tag.AttributeImageProvider;
import com.top_logic.layout.form.control.TextInputControl;
import com.top_logic.layout.form.model.FormContext;
import com.top_logic.layout.form.template.model.AbstractMember;
import com.top_logic.layout.form.template.model.Templates;
import com.top_logic.mig.html.HTMLConstants;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.TLTypePart;
import com.top_logic.model.annotate.AnnotationLookup;
import com.top_logic.model.annotate.DisplayAnnotations;
import com.top_logic.model.annotate.LabelPosition;
import com.top_logic.model.annotate.TLAnnotation;
import com.top_logic.model.annotate.TLCreateVisibility;
import com.top_logic.model.annotate.TLDynamicVisibility;
import com.top_logic.model.annotate.TLVisibility;
import com.top_logic.model.annotate.Visibility;
import com.top_logic.model.annotate.util.TLAnnotations;
import com.top_logic.model.form.definition.FormVisibility;
import com.top_logic.model.form.implementation.AbstractFormElementProvider;
import com.top_logic.model.form.implementation.FormEditorContext;
import com.top_logic.model.form.implementation.FormMode;
import com.top_logic.model.resources.TLTypePartResourceProvider;
import com.top_logic.model.util.TLModelUtil;
/**
 * Creates a template for a {@link FieldDefinition} and stores the necessary information.
 * 
 * @author <a href="mailto:iwi@top-logic.com">Isabell Wittich</a>
 */
public class FieldDefinitionTemplateProvider extends AbstractFormElementProvider<FieldDefinition> {

	private static final DisplayDimension WIDTH = dim(400, DisplayUnit.PIXEL);

	private static final DisplayDimension HEIGHT = dim(350, DisplayUnit.PIXEL);

	private static final boolean IS_TOOL = false;

	private ImageProvider _imageProvider;

	private FormMember _member;

	/**
	 * Create a new {@link FieldDefinitionTemplateProvider} for a given {@link FieldDefinition} in a
	 * given {@link InstantiationContext}.
	 */
	public FieldDefinitionTemplateProvider(InstantiationContext context, FieldDefinition config) {
		super(context, config);
	}

	private TLStructuredTypePart attribute(FormEditorContext context) {
		TLStructuredType type = context.getConcreteType();

		if (type == null) {
			type = context.getFormType();
		}

		return getPart(type);
	}

	private void createImageProvider(TLTypePart attribute) {
		_imageProvider = new AttributeImageProvider(attribute);
	}

	/**
	 * The {@link TLStructuredTypePart} of the given {@link TLStructuredType} represented by
	 * {@link #getConfig()}.
	 * 
	 * @param type
	 *        The base type to get part from. Must be a type which has a part with the configured
	 *        name.
	 * 
	 * @see FieldDefinition#getAttribute()
	 * @see #getConfig()
	 * @see #createDisplayTemplate(FormEditorContext)
	 */
	public TLStructuredTypePart getPart(TLStructuredType type) {
		return type.getPart(getConfig().getAttribute());
	}

	/**
	 * The {@link FormMember} for the {@link TLStructuredTypePart}.
	 */
	public FormMember getMember() {
		return _member;
	}

	@Override
	public boolean getWholeLine(TLStructuredType modelType) {
		if (getMember() != null) {
			return getMember().get(AbstractMember.RENDER_WHOLE_LINE);
		} else {
			TLStructuredTypePart part = modelType.getPart(getConfig().getAttribute());
			if (part == null) {
				return false;
			}
			EditContext editContext = new LocalAnnotationsEditContext(part, getConfig());
			return FieldProviders.renderWholeLine(part, editContext);
		}
	}

	@Override
	public boolean getIsTool() {
		return IS_TOOL;
	}

	@Override
	public ImageProvider getImageProvider() {
		return _imageProvider;
	}

	@Override
	public ResKey getLabel(FormEditorContext context) {
		TLStructuredTypePart part = attribute(context);
		if (part != null) {
			return TLTypePartResourceProvider.labelKey(part);
		} else if (getMember() != null) {
			return ResKey.text(getMember().getName());
		} else {
			return ResKey.NONE;
		}
	}

	@Override
	protected HTMLTemplateFragment createDisplayTemplate(FormEditorContext context) {
		TLStructuredType type = context.getFormType();
		TLStructuredTypePart part = attribute(context);
		if (part != null) {
			createImageProvider(part);
			FieldDefinition fieldDefinition = getConfig();
			FormVisibility visibility = calculateVisibility(part, fieldDefinition.getVisibility(), context.getFormMode());
			if (visibility != FormVisibility.HIDDEN) {
				FormMember member = addMember(context.getFormContext(), context.getContentGroup(), context.getModel(),
					type, part, context.getDomain(), visibility, fieldDefinition);
				if (member != null) {
					HTMLTemplateFragment result =
						createFieldTemplate(context, member, part, AttributeFormFactory.getAttributeUpdate(member),
							context.getLabelPosition());
					_member = member;
					return result;
				}
			}
				
			return contentBox(Templates.empty());
		} else {
			return noSuchAttributeError(type, getConfig().getAttribute());
		}
	}

	/**
	 * {@link HTMLTemplateFragment} to render an error message that the attribute with the given
	 * name does not exist in the given owner.
	 * 
	 * @see #noSuchAttributeErrorKey(TLStructuredType, String)
	 */
	public static HTMLTemplateFragment noSuchAttributeError(TLStructuredType type, String attribute) {
		ResKey errorMessage = noSuchAttributeErrorKey(type, attribute);

		HTMLFragment error = ErrorFragmentGenerator.errorFragment(HTMLConstants.DIV, errorMessage, null);
		return contentBox(htmlTemplate(error));
	}

	/**
	 * {@link ResKey} that states that the attribute with the given name does not exist in the given
	 * owner.
	 */
	public static ResKey noSuchAttributeErrorKey(TLStructuredType owner, String attribute) {
		String type = TLModelUtil.qualifiedName(owner);
		return I18NConstants.NO_SUCH_ATTRIBUTE__TYPE__ATTRIBUTE.fill(type, attribute);
	}

	static FormMember addMember(FormContext formContext, FormContainer contentGroup, TLObject model,
			TLStructuredType type, TLStructuredTypePart part, String domain, FormVisibility visibility,
			AnnotationLookup annotations) {
		AttributeFormContext attributeContext = (AttributeFormContext) formContext;
		FormMember member = createFormMember(attributeContext, contentGroup, type, part, model, domain, annotations);

		// Note: It makes no sense to adjust edit mode of fields for historic objects.
		if (member != null && visibility != null
			&& (model == null || model.tHistoryContext() == Revision.CURRENT_REV)) {

			FieldModeObserver.applyMode(member, visibility);

			switch (visibility) {
				case EDITABLE:
				case MANDATORY: {
					setDisabled(attributeContext, type, part, model, domain, false);
					break;
				}
				case HIDDEN:
				case DISABLED:
				case READ_ONLY: {
					setDisabled(attributeContext, type, part, model, domain, true);
					break;
				}
				case DEFAULT:
					// No change.
					break;
			}
		}
		return member;
	}

	private static void setDisabled(AttributeFormContext attributeContext, TLStructuredType type,
			TLStructuredTypePart part, TLObject model, String domain, boolean disabled) {
		TLFormObject overlay =
			model == null ? attributeContext.createObject(type, domain) : attributeContext.editObject(model);
		AttributeUpdate update = overlay.getUpdate(part);
		if (update != null) {
			update.setDisabled(disabled);
		}
	}

	static HTMLTemplateFragment createFieldTemplate(FormEditorContext context, FormMember member,
			TLStructuredTypePart part, AttributeUpdate update, LabelPosition defaultLabelPosition) {
		String memberName = member.getName();
		LabelPosition labelPosition = AttributeOperations.labelPositionOrNull(part, update);
		if (labelPosition == null) {
			labelPosition = defaultLabelPosition;
		}
		switch (labelPosition) {
			case AFTER_VALUE:
				return fieldBoxInputFirst(memberName);
			case HIDE_LABEL:
				if (context.getFormMode() == FormMode.DESIGN) {
					return fieldBox(memberName);
				} else {
					return fieldBoxNoLabel(memberName);
				}
			case PLACEHOLDER:
				if (context.getFormMode() == FormMode.DESIGN) {
					return fieldBox(memberName);
				} else {
					// Only a text input shows the label in its empty input, every other input shows
					// no label.
					member.set(TextInputControl.LABEL_PLACEHOLDER, member.getLabel());
					return fieldBoxNoLabel(memberName);
				}
			default:
				return fieldBox(memberName, labelPosition);
		}
	}

	private static FormMember createFormMember(AttributeFormContext formContext, FormContainer contentGroup,
			TLStructuredType type, TLStructuredTypePart part, TLObject model, String domain,
			AnnotationLookup annotations) {
		if (model != null) {
			return FormEditorUtil.addAnotherMetaAttribute(formContext, contentGroup, part, model, false, annotations);
		} else {
			return FormEditorUtil.addAnotherMetaAttribute(formContext, contentGroup, type, part, domain, annotations);
		}
	}

	static FormVisibility calculateVisibility(TLStructuredTypePart part, FormVisibility formVisibility,
			FormMode formMode) throws UnreachableAssertion {
		if (formVisibility != FormVisibility.DEFAULT) {
			return formVisibility;
		}

		if (part == null) {
			return FormVisibility.DEFAULT;
		}

		if (formMode == FormMode.DESIGN) {
			return FormVisibility.EDITABLE;
		}

		if (formMode == FormMode.CREATE) {
			return createFormVisibility(part);
		} else {
			return editFormVisibility(part);
		}
	}

	private static FormVisibility createFormVisibility(TLStructuredTypePart part) {
		TLCreateVisibility createVisibility = DisplayAnnotations.getCreateVisibilityAnnotation(part);
		if (createVisibility != null) {
			return formVisiblity(part, createVisibility.getValue());
		} else {
			return editFormVisibility(part);
		}
	}

	private static FormVisibility editFormVisibility(TLStructuredTypePart part) {
		TLDynamicVisibility dynamicAnotation = TLAnnotations.getAnnotation(part, TLDynamicVisibility.class);
		if (dynamicAnotation != null) {
			// Do not change, the visibility is completely controlled by the model.
			return null;
		}

		TLVisibility visibility = DisplayAnnotations.getVisibilityAnnotation(part);
		if (visibility != null) {
			return formVisiblity(part, visibility.getValue());
		} else {
			return defaultFormVisibility(part);
		}
	}

	private static FormVisibility formVisiblity(TLStructuredTypePart part, Visibility annotatedVisibility) {
		switch (annotatedVisibility) {
			case DEFAULT:
				return defaultFormVisibility(part);
			case EDITABLE:
				return FormVisibility.EDITABLE;
			case MANDATORY:
				return FormVisibility.MANDATORY;
			case HIDDEN:
				return FormVisibility.HIDDEN;
			case READ_ONLY:
				return FormVisibility.READ_ONLY;
		}
		throw new UnreachableAssertion("Unexpected visibility " + annotatedVisibility);
	}

	private static FormVisibility defaultFormVisibility(TLStructuredTypePart part) {
		if (part.isDerived()) {
			return FormVisibility.READ_ONLY;
		} else if (part.isMandatory()) {
			return FormVisibility.MANDATORY;
		} else {
			return FormVisibility.DEFAULT;
		}
	}

	@Override
	public boolean isVisible(FormEditorContext context) {
		TLStructuredType type = context.getFormType();
		FormMode formMode = context.getFormMode();
		return calculateVisibility(getPart(type), getConfig().getVisibility(), formMode) != FormVisibility.HIDDEN;
	}

	@Override
	protected DisplayDimension getDialogWidth() {
		return WIDTH;
	}

	@Override
	protected DisplayDimension getDialogHeight() {
		return HEIGHT;
	}

	private static class LocalAnnotationsEditContext extends SimpleEditContext {

		private AnnotationLookup _fieldAnnotations;

		private TLObject _model;

		LocalAnnotationsEditContext(TLStructuredTypePart attribute, AnnotationLookup localAnnotations) {
			super(attribute);
			_fieldAnnotations = localAnnotations;
		}

		@Override
		public TLObject getObject() {
			return _model;
		}

		@Override
		public <T extends TLAnnotation> T getAnnotation(Class<T> annotationType) {
			T localAnnotation = _fieldAnnotations.getAnnotation(annotationType);
			if (localAnnotation != null) {
				return localAnnotation;
			}
			return super.getAnnotation(annotationType);
		}
	}

}