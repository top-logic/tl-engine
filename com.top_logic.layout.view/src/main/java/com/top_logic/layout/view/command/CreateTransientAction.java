/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import java.util.ArrayList;
import java.util.List;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.view.security.I18NConstants;
import com.top_logic.layout.view.security.IntrinsicAccessRules;
import com.top_logic.layout.view.security.ModelAccessPolicy;
import com.top_logic.layout.view.security.WithCommandId;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.TLType;
import com.top_logic.model.impl.TransientObjectFactory;
import com.top_logic.model.util.TLModelPartRef;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.util.error.TopLogicException;

/**
 * {@link ViewAction} creating a transient object of a type, the draft a create dialog edits.
 *
 * <p>
 * The result is a fresh transient object of the {@link Config#getType() type}, as the TL-Script
 * {@code new(type, transient: true)} creates it; the action ignores its input. With a
 * {@link Config#getContainer() container}, the draft is created in the context of the container,
 * as {@code new(type, context: $container, transient: true)} creates it: the container is the
 * draft's container, and the default values of the draft are computed in its context. A
 * {@link PersistTransientAction} in the dialog later makes the draft persistent.
 * </p>
 *
 * <p>
 * With {@link Config#getIncludeSpecializations()}, and for an abstract type, the user chooses the
 * type of the draft among the type and its specializations, in a menu listing the types the user may
 * create, see {@link TypeChoice}. Closing the menu without a choice ends the command. The command is
 * offered where the user may create at least one of the types.
 * </p>
 *
 * <p>
 * The action brings its executability: the command opening the dialog is offered only where the
 * user may create an object of the type. Without a {@link Config#getContainer() container}, that is
 * checked against the security root, and a refused command is hidden. With a container, it is
 * checked in the context of the container and, with a {@link Config#getReference() reference},
 * together with the right to write that reference; a refused command is disabled. An empty
 * container channel creates the draft without container, which is checked like a creation without
 * container; with a reference, it leaves nothing to add the object to and disables the command. The
 * reference serves this check only. The dialog receives the container through the bindings of the
 * {@link OpenDialogAction}. See {@link IntrinsicAccessRules} for how a refusal is displayed. The
 * check comes after the configured rules of the command, so a configured {@link VisibleIf} hides
 * the command even where the check would only disable it.
 * </p>
 *
 * <p>
 * Where the user may create the object in the container, the approval rules of the application decide
 * about creating in the container and, with a reference, about writing it. A {@link Config#getCommandId()
 * command ID} exempts the action from the rules excluding it.
 * </p>
 *
 * <p>
 * Example: open a dialog creating a milestone of the selected project scope.
 * </p>
 *
 * <pre>
 * &lt;generic-command&gt;
 *   &lt;create-transient type="my.module:Milestone" container="selectedScope" reference="milestones"&gt;
 *     &lt;with-result&gt;
 *       &lt;open-dialog bind-input-to="model" dialog-view="create-milestone.view.xml"&gt;
 *         ...
 *       &lt;/open-dialog&gt;
 *     &lt;/with-result&gt;
 *   &lt;/create-transient&gt;
 * &lt;/generic-command&gt;
 * </pre>
 */
@InApp
public class CreateTransientAction implements ViewAction {

	/**
	 * Configuration for {@link CreateTransientAction}.
	 */
	@TagName(Config.TAG_NAME)
	public interface Config extends PolymorphicConfiguration<CreateTransientAction>, CreationContainer, WithResultActions, WithCommandId {

		/** Tag name of a {@link CreateTransientAction} in an action chain. */
		String TAG_NAME = "create-transient";

		/** Configuration name for {@link #getType()}. */
		String TYPE = "type";

		/** Configuration name for {@link #getIncludeSpecializations()}. */
		String INCLUDE_SPECIALIZATIONS = "include-specializations";

		@Override
		@ClassDefault(CreateTransientAction.class)
		Class<? extends CreateTransientAction> getImplementationClass();

		/**
		 * The type of the created object.
		 */
		@Name(TYPE)
		@Mandatory
		TLModelPartRef getType();

		/**
		 * Whether the user chooses among the {@link #getType() type} and its specializations.
		 * An abstract type always stands for this choice.
		 *
		 * <p>
		 * The concrete types the user may create are offered in a menu at the button of the command.
		 * When only one of them is left, the object is created without asking.
		 * </p>
		 */
		@Name(INCLUDE_SPECIALIZATIONS)
		boolean getIncludeSpecializations();
	}

	private final Config _config;

	/**
	 * Creates a {@link CreateTransientAction} from configuration.
	 */
	@CalledByReflection
	public CreateTransientAction(InstantiationContext context, Config config) {
		_config = config;
		CreationContainer.checkContainer(context, config);
	}

	/**
	 * The right to create an object of the type, in the context of the container if one is given.
	 */
	@Override
	public ViewExecutabilityRule getIntrinsicRule() {
		return IntrinsicAccessRules.creation(_config.getType(), _config.getContainer(), _config.getReference(),
			_config.getIncludeSpecializations(), _config.getCommandId());
	}

	/**
	 * Asks the user for the type when there is a choice.
	 */
	@Override
	public boolean changesViewState() {
		return _config.getIncludeSpecializations();
	}

	/**
	 * Creates an object of the configured type, without offering a choice.
	 */
	@Override
	public Object execute(ReactContext context, Object input) {
		return create(type(), container(context));
	}

	@Override
	public void execute(ReactContext context, Object input, Continuation continuation) {
		TLClass type = type();
		TLObject container = container(context);
		if (!_config.getIncludeSpecializations() && !type.isAbstract()) {
			continuation.resume(create(type, container));
			return;
		}

		List<TLClass> offered = offeredTypes(type, container);
		if (offered.isEmpty()) {
			throw new TopLogicException(I18NConstants.ERROR_CREATE_DENIED);
		}
		if (offered.size() == 1) {
			continuation.resume(create(offered.get(0), container));
			return;
		}
		boolean shown = TypeChoice.open(context, offered, null,
			chosen -> continuation.resume(create(chosen, container)), continuation::abort);
		if (!shown) {
			throw new IllegalStateException("No menu overlay available to choose the type of the object to create.");
		}
	}

	private TLClass type() {
		TLType type = _config.getType().resolveType();
		if (type instanceof TLClass clazz) {
			return clazz;
		}
		throw new IllegalArgumentException("The '" + Config.TYPE + "' '" + _config.getType().qualifiedName()
			+ "' of a '" + Config.TAG_NAME + "' action is not a class.");
	}

	private TLObject container(ReactContext context) {
		return CreationContainer.resolveContainer(context, _config, Config.TAG_NAME);
	}

	private static TLObject create(TLClass type, TLObject container) {
		return TransientObjectFactory.INSTANCE.createObject(type, container);
	}

	/**
	 * The types the current user may choose from.
	 */
	private List<TLClass> offeredTypes(TLClass type, TLObject container) {
		TLStructuredTypePart reference = container == null || _config.getReference() == null ? null
			: container.tType().getPart(_config.getReference());
		List<TLClass> result = new ArrayList<>();
		for (TLClass candidate : ModelAccessPolicy.concreteSpecializations(type, container)) {
			ExecutableState state = container == null
				? ModelAccessPolicy.onType(SimpleBoundCommandGroup.CREATE, candidate)
				: ModelAccessPolicy.createIn(container, reference, candidate, _config.getCommandId());
			if (state.isExecutable()) {
				result.add(candidate);
			}
		}
		return result;
	}
}
