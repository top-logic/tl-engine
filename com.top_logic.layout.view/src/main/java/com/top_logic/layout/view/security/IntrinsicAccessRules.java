/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.security;

import java.util.Collection;
import java.util.List;
import java.util.Set;

import com.top_logic.basic.Logger;
import com.top_logic.basic.listener.Registration;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.command.ActionArguments;
import com.top_logic.layout.view.command.ContextDependentRule;
import com.top_logic.layout.view.command.NullInputDisabled;
import com.top_logic.layout.view.command.ObservableRule;
import com.top_logic.layout.view.command.ViewAction;
import com.top_logic.layout.view.command.ViewExecutabilityRule;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.TLType;
import com.top_logic.model.util.TLModelPartRef;
import com.top_logic.tool.boundsec.BoundCommandGroup;
import com.top_logic.tool.execution.ExecutableState;

/**
 * The {@link ViewExecutabilityRule}s an action performing a model operation brings of its own (see
 * {@link ViewAction#getIntrinsicRule()}), so that the command offering the action is hidden or
 * disabled before the operation would fail. The rules decide after the configured rules and the
 * access checks of the command, so a configured rule hiding the command takes effect even where
 * these rules would only disable it.
 *
 * <p>
 * The rules decide on the main argument of the command, and display a refusal as derived by
 * {@link ModelAccessPolicy}. An operation on the processed object(s) is checked on every element of
 * a collection, and without an object the command is disabled. A creation without a created type is
 * nothing to check: the rule answers executable, so that it composes with a rule like
 * {@link NullInputDisabled} deciding about a missing input. A creation whose container channel is
 * empty creates its object without container and is checked as such; with a reference, there is no
 * object to add the created one to, which disables the command. A container that is no single
 * object is refused, the action creates in one container only.
 * </p>
 *
 * <p>
 * An operation or creation the access rights allow also needs the approval of the
 * {@link com.top_logic.tool.execution.service.CommandApprovalService}, see {@link ModelAccessPolicy}.
 * The rules check in addition to the access the command declares, so an action takes a
 * {@link WithCommandId#getCommandId() command ID} of its own for the approval.
 * </p>
 */
public final class IntrinsicAccessRules {

	private IntrinsicAccessRules() {
		// Static factories only.
	}

	/**
	 * The rule checking the given operation on the main argument of the command, see
	 * {@link ModelAccessPolicy#onObject(BoundCommandGroup, TLObject, TLStructuredTypePart, String)}.
	 *
	 * <p>
	 * A collection is checked on every element, like the action processes every element: a
	 * refusal that hides the command on one element hides it, otherwise the first refusal disables
	 * it. {@code null} or an empty collection is no object, which disables the command. An element
	 * that is no object is refused.
	 * </p>
	 *
	 * <p>
	 * Without an object, the {@link ActionArguments#valueType() declared type} of the main argument
	 * decides, where one is known: the command is hidden when the user may perform the operation on
	 * no object of that type (see {@link ModelAccessPolicy#isOffered(BoundCommandGroup, TLClass)}),
	 * and disabled otherwise.
	 * </p>
	 *
	 * @param operation
	 *        The operation the action performs on the object(s) it receives.
	 * @param commandId
	 *        The ID the approval rules know the command by (see {@link WithCommandId#getCommandId()}),
	 *        {@code null} for a command without ID.
	 */
	public static ViewExecutabilityRule onInput(BoundCommandGroup operation, String commandId) {
		return new InputRule(operation, commandId);
	}

	/**
	 * {@link ViewExecutabilityRule} checking an operation on the main argument of the command, see
	 * {@link IntrinsicAccessRules#onInput(BoundCommandGroup, String)}.
	 */
	private static final class InputRule implements ViewExecutabilityRule {

		private final BoundCommandGroup _operation;

		private final String _commandId;

		InputRule(BoundCommandGroup operation, String commandId) {
			_operation = operation;
			_commandId = commandId;
		}

		@Override
		public ExecutableState isExecutableFor(ActionArguments arguments) {
			Object input = arguments.value();
			TLClass type = arguments.valueType();
			if (type != null && elements(input).isEmpty() && !ModelAccessPolicy.isOffered(_operation, type)) {
				return ExecutableState.NOT_EXEC_HIDDEN;
			}
			return isExecutable(input);
		}

		@Override
		public ExecutableState isExecutable(Object input) {
			Collection<?> elements = elements(input);
			if (elements.isEmpty()) {
				return ExecutableState.NO_EXEC_NO_MODEL;
			}
			ExecutableState firstRefusal = null;
			for (Object element : elements) {
				ExecutableState state = element instanceof TLObject object
					? ModelAccessPolicy.onObject(_operation, object, null, _commandId)
					: ExecutableState.createDisabledState(ModelAccessPolicy.deniedReason(_operation));
				if (state.isHidden()) {
					return state;
				}
				if (!state.isExecutable() && firstRefusal == null) {
					firstRefusal = state;
				}
			}
			return firstRefusal != null ? firstRefusal : ExecutableState.EXECUTABLE;
		}

		/**
		 * The objects the operation is performed on: the elements of a collection, none for
		 * {@code null}, the given value otherwise.
		 */
		private static Collection<?> elements(Object input) {
			if (input == null) {
				return List.of();
			}
			if (input instanceof Collection<?> collection) {
				return collection;
			}
			return List.of(input);
		}
	}

	/**
	 * The rule checking the creation of an object.
	 *
	 * <ul>
	 * <li>With a container, the creation is checked in the context of the container and, with a
	 * reference, together with the right to write that reference of the container, see
	 * {@link ModelAccessPolicy#onCreate(TLClass, Set, TLStructuredTypePart, Object, String)}, the
	 * check of a {@link CreateAccess} as well.</li>
	 * <li>Without a container, the creation is checked against the security root, see
	 * {@link ModelAccessPolicy#onCreateWithoutContext(TLClass, Set)}. An empty container channel
	 * without reference is checked the same way, the object is created without container.</li>
	 * <li>An empty container channel with a reference leaves nothing to add the created object to,
	 * the command is disabled.</li>
	 * </ul>
	 *
	 * <p>
	 * An abstract created type is allowed where at least one of its concrete specializations may be
	 * created, see {@link ModelAccessPolicy#concreteTypes(TLClass)}.
	 * </p>
	 *
	 * <p>
	 * The created type is the given type, the type of the reference, or the type of the
	 * (transient) main argument of the command to be created, in this order.
	 * </p>
	 *
	 * @param type
	 *        The type of the created object, {@code null} for the type of the reference or of the
	 *        main argument.
	 * @param container
	 *        The channel holding the object in whose context the object is created, {@code null} for
	 *        a creation without context.
	 * @param reference
	 *        The name of the reference of the container the created object is added to,
	 *        {@code null} for none.
	 * @param includeSpecializations
	 *        Whether the choice is among the created type and its specializations also when the
	 *        created type is concrete, see
	 *        {@link ModelAccessPolicy#concreteSpecializations(TLClass, TLObject)}: the creation is
	 *        allowed where at least one of them may be created.
	 * @param commandId
	 *        The ID the approval rules know the command by (see {@link WithCommandId#getCommandId()}),
	 *        {@code null} for a command without ID.
	 * @throws IllegalArgumentException
	 *         If a reference is given without a container.
	 */
	public static ViewExecutabilityRule creation(TLModelPartRef type, ChannelRef container, String reference,
			boolean includeSpecializations, String commandId) {
		if (reference != null && container == null) {
			throw new IllegalArgumentException("The reference '" + reference + "' of a creation requires a container.");
		}
		return new CreationRule(type, container, reference, includeSpecializations, commandId);
	}

	/**
	 * {@link ViewExecutabilityRule} checking the creation of an object, see
	 * {@link IntrinsicAccessRules#creation(TLModelPartRef, ChannelRef, String, boolean, String)}.
	 */
	private static final class CreationRule implements ViewExecutabilityRule, ContextDependentRule, ObservableRule {

		private final TLModelPartRef _typeRef;

		private final ChannelRef _containerRef;

		private final String _reference;

		private final boolean _includeSpecializations;

		private final String _commandId;

		private ViewChannel _containerChannel;

		private TLClass _lastType;

		private TLObject _lastContainer;

		private Set<TLClass> _lastConcreteTypes;

		CreationRule(TLModelPartRef type, ChannelRef container, String reference, boolean includeSpecializations,
				String commandId) {
			_typeRef = type;
			_containerRef = container;
			_reference = reference;
			_includeSpecializations = includeSpecializations;
			_commandId = commandId;
		}

		@Override
		public void bind(ViewContext context) {
			_containerChannel = _containerRef != null ? context.resolveChannel(_containerRef) : null;
		}

		/**
		 * Follows the channel holding the container: a new container is a new check.
		 */
		@Override
		public Runnable observe(Runnable revalidate) {
			if (_containerChannel == null) {
				return () -> {
					// Nothing observed.
				};
			}
			Registration registration =
				_containerChannel.addListener((sender, oldValue, newValue) -> revalidate.run());
			return registration::dispose;
		}

		@Override
		public ExecutableState isExecutable(Object input) {
			if (_containerRef != null) {
				return inContainer(input);
			}
			return withoutContainer(input);
		}

		/**
		 * Checks the creation of an object without container against the security root.
		 */
		private ExecutableState withoutContainer(Object input) {
			TLClass type;
			if (_typeRef != null) {
				type = type();
				if (type == null) {
					return ExecutableState.NOT_EXEC_HIDDEN;
				}
			} else if (!(input instanceof TLObject created) || (type = classOf(created)) == null) {
				// No object to be created, nothing to check.
				return ExecutableState.EXECUTABLE;
			}
			return ModelAccessPolicy.onCreateWithoutContext(type, concreteTypes(type, null));
		}

		private ExecutableState inContainer(Object input) {
			Object containerValue = _containerChannel != null ? _containerChannel.get() : null;
			if (containerValue == null) {
				if (_reference != null) {
					// No object to add the created one to.
					return ExecutableState.NO_EXEC_NO_MODEL;
				}
				// The object is created without container.
				return withoutContainer(input);
			}
			if (!(containerValue instanceof TLObject container)) {
				// The action creates in a single container only.
				return ExecutableState.createDisabledState(I18NConstants.ERROR_CREATE_DENIED);
			}
			TLStructuredTypePart reference = null;
			if (_reference != null) {
				reference = container.tType().getPart(_reference);
				if (reference == null) {
					Logger.error("Type '" + container.tType() + "' has no reference '" + _reference
						+ "' to create an object in; the command is hidden.", IntrinsicAccessRules.class);
					return ExecutableState.NOT_EXEC_HIDDEN;
				}
			}
			TLClass type = null;
			if (_typeRef != null) {
				type = type();
				if (type == null) {
					return ExecutableState.NOT_EXEC_HIDDEN;
				}
			} else if (reference == null) {
				if (!(input instanceof TLObject created) || (type = classOf(created)) == null) {
					// No object to be created, nothing to check.
					return ExecutableState.EXECUTABLE;
				}
			} else if (!(reference.getType() instanceof TLClass referenceType)) {
				return ExecutableState.NOT_EXEC_HIDDEN;
			} else {
				type = referenceType;
			}
			return ModelAccessPolicy.onCreate(type, concreteTypes(type, container), reference, container,
				_commandId);
		}

		/**
		 * The concrete types an object of the given type is created as, remembered for the type
		 * and the container asked last.
		 */
		private Set<TLClass> concreteTypes(TLClass type, TLObject container) {
			if (type != _lastType || container != _lastContainer) {
				_lastConcreteTypes = _includeSpecializations
					? ModelAccessPolicy.concreteSpecializations(type, container)
					: ModelAccessPolicy.concreteTypes(type);
				_lastType = type;
				_lastContainer = container;
			}
			return _lastConcreteTypes;
		}

		/**
		 * The configured type, {@code null} (reported) if it does not denote a class.
		 */
		private TLClass type() {
			TLType type = _typeRef.resolveType();
			if (type instanceof TLClass clazz) {
				return clazz;
			}
			Logger.error("Type '" + _typeRef.qualifiedName() + "' of a creation is not a class; the command is hidden.",
				IntrinsicAccessRules.class);
			return null;
		}

		private static TLClass classOf(TLObject object) {
			return object.tType() instanceof TLClass clazz ? clazz : null;
		}
	}

}
