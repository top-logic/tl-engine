/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.xio.importer.expr;

import java.io.IOException;
import java.io.InputStream;
import java.util.Collection;
import java.util.Collections;

import javax.xml.stream.XMLStreamException;
import javax.xml.transform.stream.StreamSource;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.LogProtocol;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.NamedConfigMandatory;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.DefaultContainer;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.NonNullable;
import com.top_logic.basic.config.annotation.defaults.ItemDefault;
import com.top_logic.basic.i18n.log.BufferingI18NLog;
import com.top_logic.basic.i18n.log.I18NLog;
import com.top_logic.basic.io.binary.BinaryDataSource;
import com.top_logic.basic.logging.Level;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.FunctionCall;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.SideEffect;
import com.top_logic.model.search.expr.config.MethodResolver;
import com.top_logic.model.search.expr.config.operations.ArgumentDescriptor;
import com.top_logic.model.search.expr.config.operations.ScriptFunction;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;
import com.top_logic.xio.importer.XmlImporter;
import com.top_logic.xio.importer.binding.ApplicationModelBinding;
import com.top_logic.xio.importer.binding.ModelBinding;
import com.top_logic.xio.importer.binding.TransientModelBinding;
import com.top_logic.xio.importer.handlers.ConfiguredImportHandler;
import com.top_logic.xio.importer.handlers.DispatchingImporter;
import com.top_logic.xio.importer.handlers.Handler;

/**
 * {@link MethodResolver} defining a function that parses an XML stream into an object graph using a
 * configured {@link XmlImporter} declaration.
 */
@Label("XML import function")
public class ParseXml extends AbstractConfiguredInstance<ParseXml.Config<?>> implements MethodResolver {

	/**
	 * Configuration options for {@link ParseXml}.
	 */
	public interface Config<I extends ParseXml> extends PolymorphicConfiguration<I>, NamedConfigMandatory {

		/**
		 * The name of the function in scripts.
		 */
		@Override
		String getName();

		/**
		 * The import declaration describing how to interpret the parsed XML.
		 *
		 * @implNote The value is the XML serialization of an import {@link DispatchingImporter}
		 *           configuration.
		 */
		@ItemDefault(DispatchingImporter.Config.class)
		@NonNullable
		@DefaultContainer
		ConfiguredImportHandler.Config<?> getHandler();

	}

	private final ImportFunction _function;

	/**
	 * Creates a {@link ParseXml} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public ParseXml(InstantiationContext context, Config<?> config) {
		super(context, config);
		_function = new ImportFunction(config.getName(), context.getInstance(config.getHandler()));
	}

	@Override
	public ScriptFunction getFunction(String functionName) {
		return _function.getName().equals(functionName) ? _function : null;
	}

	@Override
	public Collection<String> getMethodNames() {
		return Collections.singletonList(_function.getName());
	}

	/**
	 * The function performing the import.
	 *
	 * <p>
	 * The import is performed with the {@link FunctionCall#usesSecurity() security setting} of the
	 * calling script, see
	 * {@link com.top_logic.xio.importer.binding.AbstractModelBinding#usesSecurity()}. In contrast to an
	 * import that a command triggers, the function must not become a bypass: a script that is executed
	 * with the current user's access rights must not read or write through the importer what it may not
	 * read or write directly.
	 * </p>
	 */
	private static final class ImportFunction extends ScriptFunction {

		private static final ArgumentDescriptor DESCRIPTOR = ArgumentDescriptor.builder()
			.mandatory("data")
			.optional("context")
			.optional("transient", false)
			.optional("logCreations", true)
			.build();

		private final Handler _importDefinition;

		/**
		 * Creates an {@link ImportFunction}.
		 *
		 * @param importDefinition
		 *        The top-level import {@link Handler} describing how to interpret the XML input.
		 */
		ImportFunction(String name, Handler importDefinition) {
			super(name);
			_importDefinition = importDefinition;
		}

		@Override
		public ArgumentDescriptor descriptor() {
			return DESCRIPTOR;
		}

		@Override
		public SideEffect getSideEffect(SearchExpression[] arguments) {
			return SideEffect.DATABASE;
		}

		@Override
		public Object eval(FunctionCall call, Object[] arguments, EvalContext definitions) {
			Object data = arguments[0];
			if (data == null) {
				return null;
			}
			if (!(data instanceof BinaryDataSource)) {
				throw new TopLogicException(I18NConstants.ERROR_NO_BINARY_INPUT__VALUE_EXPR.fill(data, call));
			}
			BinaryDataSource input = (BinaryDataSource) data;

			Object context = arguments[1];
			boolean transientImport = SearchExpression.asBoolean(arguments[2]);
			boolean logCreations = SearchExpression.asBoolean(arguments[3]);

			BufferingI18NLog errors = new BufferingI18NLog();
			I18NLog log = errors.filter(Level.ERROR).tee(
				new LogProtocol(ParseXml.class)
					.asI18NLog(Resources.getSystemInstance())
					.filter(Level.FATAL));

			XmlImporter importer = XmlImporter.newInstance(log, _importDefinition);
			importer.setLogCreations(logCreations);

			ModelBinding binding = transientImport
				? new TransientModelBinding(ModelService.getApplicationModel(), call.usesSecurity())
				: new ApplicationModelBinding(PersistencyLayer.getKnowledgeBase(), ModelService.getApplicationModel(),
					call.usesSecurity());

			Object result;
			try (InputStream in = input.toData().getStream()) {
				result = importer.importModel(binding, new StreamSource(in), context);
			} catch (XMLStreamException | IOException ex) {
				throw new TopLogicException(I18NConstants.ERROR_IMPORT_FAILED__EXPR.fill(call), ex);
			}

			if (errors.hasErrors()) {
				throw errors.asException(I18NConstants.ERROR_IMPORT_FAILED__EXPR.fill(call));
			}

			return result;
		}

	}

}
