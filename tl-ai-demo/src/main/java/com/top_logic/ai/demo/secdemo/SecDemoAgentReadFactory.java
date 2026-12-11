/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.demo.secdemo;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;

import com.top_logic.ai.core.agent.SecurityContext;
import com.top_logic.ai.core.security.DefaultSecurityContextFactory;
import com.top_logic.ai.core.security.ModelSecurity;
import com.top_logic.ai.core.security.RunPrincipal;
import com.top_logic.ai.core.security.SecurityContextFactory;
import com.top_logic.ai.core.security.SecurityContextProxy;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.security.ModelAccessRights;
import com.top_logic.tool.boundsec.BoundCommandGroup;
import com.top_logic.tool.boundsec.simple.CommandGroupRegistry;

/**
 * Lets an agent run reach an object only if its account may perform an operation of the
 * application on it.
 *
 * <p>
 * The recipe of the developer article {@code ai/security/data-authorization}, section "Restricting
 * what a run reads", built for the security test bed. The operation is declared in the
 * {@code <security-config>} on the types whose objects a run reaches only with it, and granted there
 * to the roles whose runs may reach them. An object of another type is not restricted. For an object
 * of a restricted type, a run may read, change and delete it only if its account may also perform
 * the operation on it.
 * </p>
 *
 * <p>
 * Everything else about the run stays as the shipped factory decides it: the tools, the agents, the
 * models, the background ceiling. The factory only narrows.
 * </p>
 */
public class SecDemoAgentReadFactory extends AbstractConfiguredInstance<SecDemoAgentReadFactory.Config<?>>
		implements SecurityContextFactory {

	/**
	 * Configuration of a {@link SecDemoAgentReadFactory}.
	 */
	public interface Config<I extends SecDemoAgentReadFactory> extends PolymorphicConfiguration<I> {

		/** @see #getOperation() */
		String OPERATION = "operation";

		/**
		 * The operation a run needs on an object of a type the operation applies to.
		 *
		 * <p>
		 * The name of one of the {@link CommandGroupRegistry command groups}, declared in the
		 * {@code <operations>} of the restricted types.
		 * </p>
		 */
		@Name(OPERATION)
		@Mandatory
		String getOperation();
	}

	/**
	 * Creates a {@link SecDemoAgentReadFactory} from configuration.
	 */
	@CalledByReflection
	public SecDemoAgentReadFactory(InstantiationContext context, Config<?> config) {
		super(context, config);
	}

	@Override
	public SecurityContext createSecurityContext(RunPrincipal run) {
		return new AgentReadContext(DefaultSecurityContextFactory.defaultContext(run), operation());
	}

	/**
	 * The configured operation, resolved when a run starts: the command groups are a service that
	 * may start after this factory.
	 */
	private BoundCommandGroup operation() {
		String name = getConfig().getOperation();
		BoundCommandGroup operation = CommandGroupRegistry.resolve(name);
		if (operation == null) {
			throw new IllegalStateException("The operation '" + name + "' of " + getClass().getSimpleName()
				+ " is no command group. Declare it in the configuration of CommandGroupRegistry.");
		}
		return operation;
	}

	/**
	 * The context of the shipped factory, with the restricted model access.
	 */
	private static final class AgentReadContext extends SecurityContextProxy {

		private final BoundCommandGroup _operation;

		private final ModelSecurity _modelSecurity;

		AgentReadContext(SecurityContext impl, BoundCommandGroup operation) {
			super(impl);
			_operation = operation;
			_modelSecurity = new AgentReadSecurity(impl.modelSecurity(), operation);
		}

		@Override
		public ModelSecurity modelSecurity() {
			return _modelSecurity;
		}

		@Override
		protected SecurityContext copy(SecurityContext narrowed) {
			return new AgentReadContext(narrowed, _operation);
		}
	}

	/**
	 * The model access of the account, restricted to the objects on which the account may also
	 * perform the operation, where the operation applies.
	 */
	private static final class AgentReadSecurity implements ModelSecurity {

		private final ModelSecurity _account;

		private final BoundCommandGroup _operation;

		AgentReadSecurity(ModelSecurity account, BoundCommandGroup operation) {
			_account = account;
			_operation = operation;
		}

		/**
		 * Whether the run may reach the given object at all.
		 */
		private boolean reaches(TLObject obj) {
			if (obj == null || !ModelAccessRights.getInstance().getObjectOperations(obj).appliesTo(_operation)) {
				return true;
			}
			return _account.canPerform(obj, _operation);
		}

		@Override
		public boolean canDiscover(TLObject obj) {
			return _account.canDiscover(obj) && reaches(obj);
		}

		@Override
		public boolean canRead(TLObject obj) {
			return _account.canRead(obj) && reaches(obj);
		}

		@Override
		public boolean canRead(TLObject obj, TLStructuredTypePart attribute) {
			return _account.canRead(obj, attribute) && reaches(obj);
		}

		@Override
		public boolean canWrite(TLObject obj) {
			return _account.canWrite(obj) && reaches(obj);
		}

		@Override
		public boolean canWrite(TLObject obj, TLStructuredTypePart attribute) {
			return _account.canWrite(obj, attribute) && reaches(obj);
		}

		@Override
		public boolean canDelete(TLObject obj) {
			return _account.canDelete(obj) && reaches(obj);
		}

		@Override
		public boolean canCreate(TLClass type, TLObject context) {
			return _account.canCreate(type, context);
		}

		@Override
		public boolean canCreate(TLObject parent, TLStructuredTypePart compositionAttribute, TLClass type) {
			return _account.canCreate(parent, compositionAttribute, type) && reaches(parent);
		}

		@Override
		public boolean canSetInitial(TLObject draft, TLStructuredTypePart attribute) {
			return _account.canSetInitial(draft, attribute);
		}

		@Override
		public boolean canPerform(TLObject obj, BoundCommandGroup operation) {
			return _account.canPerform(obj, operation) && reaches(obj);
		}

		@Override
		public <T extends TLObject> List<T> filterReadable(Collection<T> objects) {
			List<T> result = new ArrayList<>();
			for (T object : _account.filterReadable(objects)) {
				if (reaches(object)) {
					result.add(object);
				}
			}
			return result;
		}

		@Override
		public Set<TLClass> accessibleTypes(BoundCommandGroup operation) {
			return _account.accessibleTypes(operation);
		}
	}

}
