/*
 * SPDX-FileCopyrightText: 2020 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.model.check;

import com.top_logic.basic.Logger;
import com.top_logic.basic.col.Sink;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.util.ComputationEx2;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.provider.FormerLabel;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.model.TLModelPart;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.util.ToConstraintMessage;
import com.top_logic.model.resources.TLTypePartResourceProvider;
import com.top_logic.model.security.DiscoverRight;
import com.top_logic.model.security.ModelAccessRights;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.util.TLContext;

/**
 * Base class for {@link InstanceCheck} testing a single attribute.
 * 
 * @see #getAttribute()
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public abstract class AbstractInstanceCheck implements InstanceCheck {

	private final TLStructuredTypePart _attribute;

	/**
	 * Creates a {@link AbstractInstanceCheck}.
	 *
	 * @param attribute
	 *        See {@link #getAttribute()}.
	 */
	public AbstractInstanceCheck(TLStructuredTypePart attribute) {
		_attribute = attribute;
	}

	/**
	 * The attribute that has the constraint to be checked.
	 */
	public final TLStructuredTypePart getAttribute() {
		return _attribute;
	}

	@Override
	public final void check(Sink<ResKey> problems, TLObject object) {
		if (!getAttribute().tValid()) {
			return;
		}

		internalCheck(problems, object);
	}

	/**
	 * Implementation of {@link #check(Sink, TLObject)}.
	 */
	protected abstract void internalCheck(Sink<ResKey> problems, TLObject object);

	/**
	 * The value of the checked attribute of the given object.
	 */
	protected final Object getValue(TLObject object) {
		return object.tValue(getAttribute());
	}

	/**
	 * Wraps the given problem with location information where the problematic value is located.
	 *
	 * <p>
	 * The message is for the current user, whereas the check sees all values. For an object that the
	 * user may not discover, or an attribute that the user may not read, it therefore only tells that
	 * there is a problem, see
	 * {@link com.top_logic.util.model.I18NConstants#ERROR_HIDDEN_RULE_VIOLATED}; the problem itself is
	 * logged. Other objects named by the problem that the user may not discover are masked. This also
	 * holds while the access checks are switched off, as in a commit.
	 * </p>
	 */
	protected final ResKey withLocation(TLObject object, ResKey problem) {
		boolean visible = asUser(() -> isVisible(object));
		ResKey message = visible ? asUser(() -> ToConstraintMessage.maskUndiscoverable(problem)) : problem;
		ResKey located = I18NConstants.ERROR_CONSTRAINT_VIOLATED__OBJECT_ATTRIBUTE_MESSAGE.fill(label(object),
			label(_attribute), withLabels(message));
		if (!visible) {
			Logger.info("Constraint violated at a value hidden from the user: " + located, AbstractInstanceCheck.class);
			return com.top_logic.util.model.I18NConstants.ERROR_HIDDEN_RULE_VIOLATED;
		}
		return located;
	}

	/**
	 * Whether the current user may see the checked attribute of the given object.
	 */
	private boolean isVisible(TLObject object) {
		ModelAccessRights rights = ModelAccessRights.getInstance();
		Person user = TLContext.currentUser();
		// An object created in the transaction holds no roles yet, its rights are the initial ones.
		return DiscoverRight.isDiscoverable(user, object)
			&& rights.isAllowed(user, object, _attribute, SimpleBoundCommandGroup.READ)
			&& rights.isAllowedInitial(user, object, _attribute, SimpleBoundCommandGroup.READ);
	}

	/**
	 * Computes the given value with the rights of the current user, for the system without access
	 * checks.
	 */
	private static <T> T asUser(ComputationEx2<T, RuntimeException, RuntimeException> job) {
		boolean checked = TLContext.currentUser() != null || !ThreadContext.isSecurityBypassed();
		return ThreadContext.withSecurityChecks(checked, job);
	}

	/**
	 * The given message with each object it names replaced by its label.
	 *
	 * <p>
	 * The message is displayed after the transaction failed: an object created in it has no label
	 * then.
	 * </p>
	 */
	private ResKey withLabels(ResKey message) {
		Object[] arguments = message.arguments();
		if (arguments == null) {
			return message;
		}
		Object[] labels = arguments.clone();
		boolean changed = false;
		for (int n = 0; n < labels.length; n++) {
			if (labels[n] instanceof TLObject object && !(object instanceof TLModelPart)) {
				labels[n] = label(object);
				changed = true;
			}
		}
		return changed ? message.plain().asResKeyN().fill(labels) : message;
	}

	/**
	 * A label for the given attribute.
	 */
	protected Object label(TLStructuredTypePart attribute) {
		return TLTypePartResourceProvider.labelKey(attribute);
	}

	/**
	 * A label for the given object.
	 *
	 * <p>
	 * An object that lost its label by the checked change is named by its {@link FormerLabel}.
	 * </p>
	 */
	protected Object label(TLObject object) {
		// The LabelProviderService is not started when the system boots and the first checks
		// happen. Since it depends on the ModelService, it is not possible to declare a dependency
		// on the LabelProviderService.
		if (LabelProviderService.Module.INSTANCE.isActive()) {
			String label = MetaLabelProvider.INSTANCE.getLabel(object);
			if (label == null || label.isEmpty()) {
				if (object != null) {
					String former = FormerLabel.get(object, stored -> asUser(() -> DiscoverRight.isDiscoverable(stored)));
					if (former != null) {
						return former;
					}
					return I18NConstants.OBJECT_WITHOUT_NAME__TYPE.fill(object.tType());
				}
			}
			return label;
		} else {
			if (object == null) {
				return "null";
			}
			return object.toString();
		}
	}

}
