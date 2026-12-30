/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations.binary;

import java.util.Collection;
import java.util.List;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.misc.DescendingConfigurationItemVisitor;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModel;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.factory.TLFactory;
import com.top_logic.model.impl.TransientObjectFactory;
import com.top_logic.model.instance.importer.XMLInstanceImporter;
import com.top_logic.model.instance.importer.resolver.InstanceResolver;
import com.top_logic.model.search.expr.CreateObject;
import com.top_logic.model.search.expr.I18NConstants;
import com.top_logic.model.search.expr.Update;
import com.top_logic.model.search.script.WithScriptSecurity;
import com.top_logic.model.security.DeleteRight;
import com.top_logic.model.security.DiscoverRight;
import com.top_logic.model.security.ModelAccessRights;
import com.top_logic.util.TLContext;
import com.top_logic.util.error.TopLogicException;

/**
 * {@link XMLInstanceImporter} that creates, changes and deletes only what the current user may.
 *
 * <p>
 * The import asks for the same rights as the corresponding functions: {@link CreateObject} for each
 * new object, {@link Update} for each stored value, and
 * {@link com.top_logic.model.search.expr.DeleteObject} for each part it deletes. The scripts of the
 * resolvers in the file are evaluated with the rights of the user, too.
 * </p>
 */
class SecuredInstanceImporter extends XMLInstanceImporter {

	/**
	 * Creates a {@link SecuredInstanceImporter}.
	 */
	SecuredInstanceImporter(TLModel model, TLFactory factory) {
		super(model, factory);
	}

	/**
	 * The file is an input of the user, so it cannot decide that one of its scripts is evaluated
	 * {@link WithScriptSecurity#isWithoutSecurity() without access checks}.
	 */
	@Override
	protected InstanceResolver createResolver(PolymorphicConfiguration<? extends InstanceResolver> config) {
		new SecurityEnabler().handleProperties(config);
		return super.createResolver(config);
	}

	@Override
	protected void checkCreate(TLClass type, TLObject container) {
		if (getFactory() == TransientObjectFactory.INSTANCE) {
			// A transient object is not stored.
			return;
		}
		if (!ModelAccessRights.getInstance().isAllowedCreate(TLContext.currentUser(), type, container)) {
			throw new TopLogicException(I18NConstants.CREATE_PERMISSION_DENIED__TYPE.fill(type));
		}
	}

	@Override
	protected void checkWrite(TLObject object, TLStructuredTypePart part) {
		if (DiscoverRight.isMasked(object)) {
			// Found by its global ID only, the user must not learn more about it.
			throw new TopLogicException(
				I18NConstants.WRITE_PERMISSION_DENIED__OBJECT_ATTRIBUTE.fill(object.tType(), part));
		}
		Update.checkWritePermission(object, part);
	}

	@Override
	protected void checkTargets(TLObject object, TLStructuredTypePart part, Object value) {
		DiscoverRight.checkNewTargets(object, part, value);
	}

	@Override
	protected void checkDelete(TLObject container, TLStructuredTypePart part, TLObject child) {
		DeleteRight.checkRemovedPart(container, part, child);
	}

	@Override
	protected Object displayed(Object value) {
		if (value instanceof Collection<?> collection) {
			List<Object> result = collection.stream().map(this::displayed).toList();
			return result;
		}
		return DiscoverRight.isMasked(value) ? com.top_logic.model.security.I18NConstants.MASKED_VALUE : value;
	}

	/**
	 * Lets all scripts in a configuration check the access rights.
	 */
	private static final class SecurityEnabler extends DescendingConfigurationItemVisitor {

		@Override
		protected void handleProperties(ConfigurationItem item) {
			if (item instanceof WithScriptSecurity script && script.isWithoutSecurity()) {
				script.setWithoutSecurity(false);
			}
			super.handleProperties(item);
		}

		@Override
		protected void handleItemProperty(ConfigurationItem item, PropertyDescriptor property,
				ConfigurationItem value) {
			if (owned(property)) {
				super.handleItemProperty(item, property, value);
			}
		}

		@Override
		protected void handleListProperty(ConfigurationItem item, PropertyDescriptor property,
				List<? extends ConfigurationItem> value) {
			if (owned(property)) {
				super.handleListProperty(item, property, value);
			}
		}

		/** Whether the value is a part of the item, and does not lead back to its container. */
		private boolean owned(PropertyDescriptor property) {
			return !property.hasContainerAnnotation() && !property.isDerived();
		}

		@Override
		protected void handlePlainProperty(ConfigurationItem item, PropertyDescriptor property) {
			// Contains no script configuration.
		}

	}

}
