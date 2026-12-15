/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.model.search.expr.config.operations;

import java.util.Collection;
import java.util.Collections;
import java.util.Optional;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.module.BasicRuntimeModule;
import com.top_logic.basic.module.ManagedClass;
import com.top_logic.basic.treexf.TreeMaterializer.Factory;
import com.top_logic.layout.DisplayContext;
import com.top_logic.model.search.expr.config.MethodResolver;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.search.expr.config.operations.MethodBuilder;

/**
 * Test {@link MethodResolver} defining the function {@link #FUNCTION} only after it was
 * {@link #setAvailable(boolean) made available}, like a resolver of a service starting after the
 * {@link SearchBuilder}.
 *
 * @see TestRequiresOperation
 */
public class LateMethodResolver implements MethodResolver {

	/**
	 * The name of the function this resolver defines.
	 */
	public static final String FUNCTION = "testLateFunction";

	/**
	 * Singleton {@link LateMethodResolver} instance.
	 */
	public static final LateMethodResolver INSTANCE = new LateMethodResolver();

	private boolean _available;

	private MethodBuilder<?> _builder;

	private BasicRuntimeModule<?> _definingService;

	/**
	 * Module of a service that no application starts.
	 */
	public static final class NeverStarted extends BasicRuntimeModule<ManagedClass> {

		/**
		 * Singleton {@link NeverStarted} instance.
		 */
		public static final NeverStarted INSTANCE = new NeverStarted();

		private NeverStarted() {
			// Singleton constructor.
		}

		@Override
		public Collection<? extends Class<? extends BasicRuntimeModule<?>>> getDependencies() {
			return NO_DEPENDENCIES;
		}

		@Override
		public Class<ManagedClass> getImplementation() {
			return ManagedClass.class;
		}

		@Override
		protected ManagedClass newImplementationInstance() {
			throw new UnsupportedOperationException();
		}

	}

	private LateMethodResolver() {
		// Singleton constructor.
	}

	/**
	 * Defines or drops the function of this resolver.
	 */
	public void setAvailable(boolean available) {
		if (available && _builder == null) {
			try {
				@SuppressWarnings("unchecked")
				MethodBuilder.Config<?> config = (MethodBuilder.Config<?>) TypedConfiguration
					.createConfigItemForImplementationClass(OperationCheckedMethod.Builder.class);
				config.setName(FUNCTION);
				_builder = SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(config);
			} catch (ConfigurationException ex) {
				throw new IllegalStateException(ex);
			}
		}
		_available = available;
	}

	/**
	 * Sets the service this resolver reports to {@link #getDefiningService() define} its functions.
	 */
	public void setDefiningService(BasicRuntimeModule<?> definingService) {
		_definingService = definingService;
	}

	@Override
	public boolean isAvailable() {
		return _available;
	}

	@Override
	public BasicRuntimeModule<?> getDefiningService() {
		return _definingService;
	}

	@Override
	public MethodBuilder<?> getMethodBuilder(String functionName) {
		return _available && FUNCTION.equals(functionName) ? _builder : null;
	}

	@Override
	public Collection<String> getMethodNames() {
		return _available ? Collections.singletonList(FUNCTION) : Collections.emptyList();
	}

	@Override
	public Factory getFactory(Object type) {
		return null;
	}

	@Override
	public Optional<String> getDocumentation(DisplayContext context, String functionName) {
		return Optional.empty();
	}

}
