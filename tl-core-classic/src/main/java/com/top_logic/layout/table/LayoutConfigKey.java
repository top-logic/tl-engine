/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.table;

import com.top_logic.basic.col.Mapping;
import com.top_logic.layout.form.FormHandler;
import com.top_logic.layout.form.FormMember;
import com.top_logic.layout.form.model.FormContext;
import com.top_logic.mig.html.layout.ComponentName;
import com.top_logic.mig.html.layout.LayoutComponent;
import com.top_logic.mig.html.layout.LayoutConstants;

/**
 * Factory for personalization {@link ConfigKey}s that are derived from the components and form
 * fields of a layout.
 */
public class LayoutConfigKey {

	/**
	 * Creates a {@link ConfigKey} that takes its name from the given {@link FormMember}.
	 * 
	 * @param field
	 *        The source of the qualified name.
	 * @param fieldNameMapping
	 *        The algorithm to compute the field name part of the configuration key.
	 */
	public static ConfigKey field(Mapping<FormMember, String> fieldNameMapping, FormMember field) {
		return new FieldKey(field, fieldNameMapping);
	}

	/**
	 * Creates a {@link ConfigKey} that takes its name from the given {@link FormMember}. Uses
	 * {@link FormMember#QUALIFIED_NAME_MAPPING} as field name mapping.
	 * 
	 * @param field
	 *        The source of the qualified name.
	 */
	public static ConfigKey field(FormMember field) {
		return field(FormMember.QUALIFIED_NAME_MAPPING, field);
	}

	/**
	 * Creates a {@link ConfigKey} that takes its name from the given {@link LayoutComponent}.
	 * 
	 * @param component
	 *        The source of the qualified name.
	 */
	public static ConfigKey component(final LayoutComponent component) {
		if (ConfigKey.preventPersonalization(component)) {
			return ConfigKey.none();
		}

		if (LayoutConstants.hasSynthesizedName(component)) {
			return ConfigKey.none();
		}

		return new ConfigKey() {
			@Override
			public String get() {
				return component.getName().qualifiedName();
			}
		};
	}

	/**
	 * Creates a {@link ConfigKey} that takes its name from the given {@link LayoutComponent}.
	 * 
	 * @param component
	 *        The source of the qualified name.
	 * @param partName
	 *        A name that uniquely distinguishes multiple personalization of the same component.
	 */
	public static ConfigKey part(final LayoutComponent component, final String partName) {
		if (ConfigKey.preventPersonalization(component)) {
			return ConfigKey.none();
		}

		if (LayoutConstants.hasSynthesizedName(component)) {
			return ConfigKey.none();
		}

		return new ConfigKey() {
			@Override
			public String get() {
				return component.getName().qualifiedName() + partName;
			}
		};
	}

	private static class FieldKey extends ConfigKey {
		private final Mapping<FormMember, String> _fieldNameMapping;

		private FormMember _field;

		FieldKey(FormMember field, Mapping<FormMember, String> fieldKeyMapping) {
			_field = field;
			_fieldNameMapping = fieldKeyMapping;
		}

		@Override
		public String get() {
			if (ConfigKey.preventPersonalization(_field)) {
				return null;
			}

			FormContext formContext = _field.getFormContext();
			if (formContext == null) {
				// The field is no longer attached to a form. This can happen, if a TableField is
				// constructed, added to a form and directly removed from the form. This leaves a
				// TableViewModelEnforcer attached to the context later on trying to load the
				// corresponding TableViewModel. But since the field no longer has a FormContext,
				// resolving the configuration key fails.
				return null;
			}
			FormHandler owner = formContext.getOwningModel();
			if (owner instanceof LayoutComponent) {
				ComponentName componentName = ((LayoutComponent) owner).getName();
				if (LayoutConstants.isSyntheticName(componentName)) {
					return null;
				} else {
					return componentName.qualifiedName() + "." + getFieldName();
				}
			} else {
				return getFieldName();
			}
		}

		private String getFieldName() {
			return _fieldNameMapping.map(_field);
		}
	}

	/**
	 * Creates a {@link ConfigKey} used for layout size persistence, that takes its name from the
	 * given {@link LayoutComponent}.
	 * 
	 * @param component
	 *        The source of the qualified name.
	 */
	public static ConfigKey componentSize(LayoutComponent component) {
		return part(component, "layoutSize");
	}

	/**
	 * Creates a {@link ConfigKey}, e.g. used for dialog size persistence, that takes its name from
	 * the given {@link LayoutComponent}.
	 * 
	 * @param component
	 *        The source of the qualified name.
	 */
	public static ConfigKey windowSize(LayoutComponent component) {
		return part(component, "windowSize");
	}

}
