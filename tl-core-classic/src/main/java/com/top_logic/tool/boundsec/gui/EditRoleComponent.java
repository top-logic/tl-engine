/*
 * SPDX-FileCopyrightText: 2004 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tool.boundsec.gui;

import java.util.Map;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.defaults.StringDefault;
import com.top_logic.basic.util.ResKey;
import com.top_logic.dob.meta.MOClass;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.layout.form.FormContainer;
import com.top_logic.layout.form.FormField;
import com.top_logic.layout.form.component.AbstractApplyCommandHandler;
import com.top_logic.layout.form.component.AbstractCreateCommandHandler;
import com.top_logic.layout.form.component.AbstractCreateComponent;
import com.top_logic.layout.form.component.AbstractDeleteCommandHandler;
import com.top_logic.layout.form.component.EditComponent;
import com.top_logic.layout.form.constraints.RegExpConstraint;
import com.top_logic.layout.form.constraints.StringLengthConstraint;
import com.top_logic.layout.form.model.FormContext;
import com.top_logic.layout.form.model.StringField;
import com.top_logic.mig.html.layout.LayoutComponent;
import com.top_logic.model.TLObject;
import com.top_logic.model.annotate.security.RoleConfig;
import com.top_logic.tool.boundsec.BoundHelper;
import com.top_logic.tool.boundsec.wrap.BoundedRole;
import com.top_logic.tool.execution.CombinedExecutabilityRule;
import com.top_logic.tool.execution.ExecutabilityRule;
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.util.FormBinding;
import com.top_logic.util.FormFieldHelper;
import com.top_logic.util.error.TopLogicException;

/**
 * Component to edit, create and delete Bound(ed)Roles.
 *
 * @author <a href="mailto:kha@top-logic.com">kha</a>
 */
public abstract class EditRoleComponent extends EditComponent {

    /** Name of the field for the name of the role. */
    public static final String FIELD_NAME = BoundedRole.NAME_ATTRIBUTE;

    /** Name of the field for the description of the role. */
    public static final String FIELD_DESC = BoundedRole.ATTRIBUTE_DESCRIPTION;

    /** Name of the field for the system flag of the role. */
    public static final String FIELD_SYSTEM = BoundedRole.ROLE_SYSTEM;

	/**
	 * Configuration of the {@link EditRoleComponent}.
	 * 
	 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
	 */
	public interface Config extends EditComponent.Config {

		@Override
		@StringDefault(ApplyRoleCommand.COMMAND_ID)
		String getApplyCommand();

		@Override
		@StringDefault(DeleteRoleCommand.COMMAND_ID)
		String getDeleteCommand();

	}

	/**
	 * Creates a new instance of this class.
	 */
    public EditRoleComponent(InstantiationContext context, Config atts) throws ConfigurationException {
        super(context, atts);
    }

    @Override
    public FormContext createFormContext() {
        FormContext context = new FormContext(this);
        BoundedRole role = (BoundedRole)getModel();
        if (role != null) {
			MOClass roleType = (MOClass) role.tTable();

            FormFieldHelper fieldHelper = new FormFieldHelper(getResPrefix());

			{
				StringField field =
					fieldHelper.createStringField(FIELD_NAME, role.getName(), null, context, false, true);
				FormBinding.addSizeConstraint(field, roleType, BoundedRole.NAME_ATTRIBUTE);
			}

			context.addMember(createDescriptionField(FIELD_DESC, role.getDescriptionKey()));

            fieldHelper.createBooleanField(FIELD_SYSTEM, role.isSystem(), null, context, !BoundHelper.getInstance().isAllowChangeDeleteProtection(), false);
        }
        return context;
    }

	/**
	 * Creates the field editing the {@link BoundedRole#getDescriptionKey() description} of the
	 * role in all languages of the application.
	 *
	 * @param name
	 *        The name of the field, {@link #FIELD_DESC}.
	 * @param description
	 *        The description of the edited role, <code>null</code> for a role without one.
	 * @return The field whose value is the description as {@link ResKey}.
	 */
	protected abstract FormField createDescriptionField(String name, ResKey description);

    @Override
	protected boolean supportsInternalModel(Object anObject) {
        return anObject instanceof BoundedRole;
    }

    /**
     * Apply command handler for Bounded roles.
     */
	public static class ApplyRoleCommand extends AbstractApplyCommandHandler {

        /** The ID of this command. */
        public static final String COMMAND_ID = "applyRole";

        public ApplyRoleCommand(InstantiationContext context, Config config) {
			super(context, config);
        }

        @Override
		protected boolean storeChanges(LayoutComponent component, FormContext formContext, Object model) {
            BoundedRole role = (BoundedRole)model;
            FormField field = FormFieldHelper.getField(formContext.getMember(FIELD_NAME));
            if (field.isChanged()) {
                role.setName((String)field.getValue());
            }
            field = FormFieldHelper.getField(formContext.getMember(FIELD_DESC));
            if (field.isChanged()) {
				role.setDescription((ResKey) field.getValue());
            }
            field = FormFieldHelper.getField(formContext.getMember(FIELD_SYSTEM));
            if (field.isChanged()) {
                role.setIsSystem(FormFieldHelper.getbooleanValue(field));
            }
            return true;
        }

        @Override
		@Deprecated
        public ExecutabilityRule createExecutabilityRule() {
            return super.createExecutabilityRule();
//            return new CombinedExecutabilityRule(super.getExecutabilityRule(), new ExecutabilityRule() {
//                public ExecutableState isExecutable(LayoutComponent aComponent, Map aSomeValues) {
//                    BoundedRole theRole = (BoundedRole) aComponent.getModel();
//                    if (theRole.isSystem()) {
//                        return ExecutableState.NOT_EXEC_DISABLED;
////                        return ExecutableState.createDisabledState("admin.role.edit.deleteRole.disabled.isSystem");
//                    }
//                    return ExecutableState.EXECUTABLE;
//                }
//            });
        }

    }



    /**
     * Handler to create new roles.
     */
    public static class NewRoleCommand extends AbstractCreateCommandHandler {

        /** The ID of this command. */
        public static final String COMMAND_ID = "newRole";

        public NewRoleCommand(InstantiationContext context, Config config) {
            super(context, config);
        }

        @Override
		public Object createObject(LayoutComponent component, Object createContext, FormContainer formContainer,
				Map<String, Object> arguments) {
            String name = FormFieldHelper.getStringValue(formContainer.getField(FIELD_NAME));
			BoundedRole theRole = BoundedRole.createBoundedRole(name);
			theRole.setIsSystem(false);
			return theRole;
        }

    }



    /**
     * Delete handler for roles.
     */
    public static class DeleteRoleCommand extends AbstractDeleteCommandHandler {

        /** The ID of this command. */
        public static final String COMMAND_ID = "deleteRole";

        public DeleteRoleCommand(InstantiationContext context, Config config) {
			super(context, config);
        }

        @Override
        protected void deleteObject(LayoutComponent component, Object model, Map<String, Object> arguments) {
			checkRole(model);
			((BoundedRole) model).tDelete();
		}

		@Override
		protected void deleteObjects(LayoutComponent component, Iterable<?> elements, Map<String, Object> arguments) {
			elements.forEach(this::checkRole);
			@SuppressWarnings("unchecked")
			Iterable<? extends TLObject> roles = (Iterable<? extends TLObject>) elements;
			KBUtils.deleteAll(roles);
		}

		private void checkRole(Object model) {
			if (!(model instanceof BoundedRole)) {
				throw new TopLogicException(I18NConstants.ERROR_NOT_A_ROLE__ELEMENT.fill(model));
			}
		}

        @Override
		@Deprecated
        public ExecutabilityRule createExecutabilityRule() {
            return CombinedExecutabilityRule.combine(super.createExecutabilityRule(), new ExecutabilityRule() {
                @Override
				public ExecutableState isExecutable(LayoutComponent aComponent, Object model, Map<String, Object> aSomeValues) {
					BoundedRole theRole = (BoundedRole) model;
					if (theRole != null && theRole.isSystem()) {
                        return ExecutableState.createDisabledState(I18NConstants.ERROR_SYSTEM_ROLE_CANNOT_BE_DETETED);
                    }
                    return ExecutableState.EXECUTABLE;
                }
            });
        }
    }



    /**
     * Component to create new roles.
     */
    public static class NewRoleComponent extends AbstractCreateComponent {

		/**
		 * Configuration for the {@link NewRoleComponent}.
		 * 
		 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
		 */
		public interface Config extends AbstractCreateComponent.Config {

			@StringDefault(NewRoleCommand.COMMAND_ID)
			@Override
			String getCreateHandler();

		}

        /**
         * Creates a new instance of this class.
         */
        public NewRoleComponent(InstantiationContext context, Config someAttrs) throws ConfigurationException {
            super(context, someAttrs);
        }

        @Override
        public FormContext createFormContext() {
            FormContext context = new FormContext(this);
            FormFieldHelper fieldHelper = new FormFieldHelper(getResPrefix());
            StringField field = fieldHelper.createStringField(FIELD_NAME, null, null, context, false, true);
            field.addConstraint(new StringLengthConstraint(1, 128));
			field.addConstraint(new RegExpConstraint(RoleConfig.ROLE_NAME_PATTERN));

            return context;
        }
    }

}
