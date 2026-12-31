/*
 * SPDX-FileCopyrightText: 2018 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config;

import static com.top_logic.mig.html.HTMLConstants.*;
import static com.top_logic.model.search.expr.SearchExpressionFactory.*;
import static com.top_logic.model.search.expr.SearchExpressions.*;

import java.io.IOException;
import java.io.InputStream;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.stream.Collectors;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.NamedConstant;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.NamedConfigMandatory;
import com.top_logic.basic.config.NamedConfiguration;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.module.BasicRuntimeModule;
import com.top_logic.basic.module.ConfiguredManagedClass;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.basic.module.ServiceCategory;
import com.top_logic.basic.module.ServiceDependencies;
import com.top_logic.basic.module.TypedRuntimeModule;
import com.top_logic.basic.module.category.ScriptingCategory;
import com.top_logic.basic.treexf.FactoryResolver;
import com.top_logic.basic.treexf.TreeMaterializer;
import com.top_logic.basic.treexf.TreeMaterializer.Factory;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey.Builder;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.layout.DisplayContext;
import com.top_logic.model.TLModel;
import com.top_logic.model.TLType;
import com.top_logic.model.TLTypePart;
import com.top_logic.model.search.expr.CompareKind;
import com.top_logic.model.search.expr.DynamicAll;
import com.top_logic.model.search.expr.DynamicGet;
import com.top_logic.model.search.expr.DynamicInstanceOf;
import com.top_logic.model.search.expr.DynamicReferers;
import com.top_logic.model.search.expr.DynamicSet;
import com.top_logic.model.search.expr.Foreach;
import com.top_logic.model.search.expr.GenericMethodWithSecurity;
import com.top_logic.model.search.expr.Recursion;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.SearchExpressionFactory;
import com.top_logic.model.search.expr.SearchExpressions;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.config.dom.Expr.Access;
import com.top_logic.model.search.expr.config.dom.Expr.Add;
import com.top_logic.model.search.expr.config.dom.Expr.And;
import com.top_logic.model.search.expr.config.dom.Expr.Apply;
import com.top_logic.model.search.expr.config.dom.Expr.Arg;
import com.top_logic.model.search.expr.config.dom.Expr.Assign;
import com.top_logic.model.search.expr.config.dom.Expr.At;
import com.top_logic.model.search.expr.config.dom.Expr.Attribute;
import com.top_logic.model.search.expr.config.dom.Expr.AttributeContent;
import com.top_logic.model.search.expr.config.dom.Expr.AttributeContents;
import com.top_logic.model.search.expr.config.dom.Expr.Block;
import com.top_logic.model.search.expr.config.dom.Expr.Chain;
import com.top_logic.model.search.expr.config.dom.Expr.Cmp;
import com.top_logic.model.search.expr.config.dom.Expr.Define;
import com.top_logic.model.search.expr.config.dom.Expr.Div;
import com.top_logic.model.search.expr.config.dom.Expr.EmbeddedExpression;
import com.top_logic.model.search.expr.config.dom.Expr.EndTag;
import com.top_logic.model.search.expr.config.dom.Expr.Eq;
import com.top_logic.model.search.expr.config.dom.Expr.False;
import com.top_logic.model.search.expr.config.dom.Expr.Html;
import com.top_logic.model.search.expr.config.dom.Expr.HtmlContent;
import com.top_logic.model.search.expr.config.dom.Expr.Method;
import com.top_logic.model.search.expr.config.dom.Expr.Mod;
import com.top_logic.model.search.expr.config.dom.Expr.ModuleLiteral;
import com.top_logic.model.search.expr.config.dom.Expr.Mul;
import com.top_logic.model.search.expr.config.dom.Expr.Not;
import com.top_logic.model.search.expr.config.dom.Expr.Null;
import com.top_logic.model.search.expr.config.dom.Expr.NumberLiteral;
import com.top_logic.model.search.expr.config.dom.Expr.Operation;
import com.top_logic.model.search.expr.config.dom.Expr.Or;
import com.top_logic.model.search.expr.config.dom.Expr.PartLiteral;
import com.top_logic.model.search.expr.config.dom.Expr.ResKeyLiteral;
import com.top_logic.model.search.expr.config.dom.Expr.ResKeyLiteral.LangStringConfig;
import com.top_logic.model.search.expr.config.dom.Expr.ResKeyReference;
import com.top_logic.model.search.expr.config.dom.Expr.SingletonLiteral;
import com.top_logic.model.search.expr.config.dom.Expr.StartTag;
import com.top_logic.model.search.expr.config.dom.Expr.StringLiteral;
import com.top_logic.model.search.expr.config.dom.Expr.Sub;
import com.top_logic.model.search.expr.config.dom.Expr.TextContent;
import com.top_logic.model.search.expr.config.dom.Expr.True;
import com.top_logic.model.search.expr.config.dom.Expr.TypeLiteral;
import com.top_logic.model.search.expr.config.dom.Expr.Var;
import com.top_logic.model.search.expr.config.dom.Expr.Wrapped;
import com.top_logic.model.search.expr.config.dom.ExprVisitor;
import com.top_logic.model.search.expr.config.operations.FunctionOperations;
import com.top_logic.model.search.expr.config.operations.MethodBuilder;
import com.top_logic.model.search.expr.config.operations.TextKind;
import com.top_logic.model.search.expr.documentation.DocumentationConstants;
import com.top_logic.model.search.expr.html.AttributeMacro;
import com.top_logic.model.search.ui.help.HelpPageIndex;
import com.top_logic.model.search.ui.help.HelpPageIndex.Page;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.BoundCommandGroup;
import com.top_logic.tool.boundsec.simple.CommandGroupRegistry;
import com.top_logic.util.Resources;

/**
 * {@link ExprVisitor} that creates operational {@link SearchExpression} from an {@link Expr} parse
 * tree.
 * 
 * @see #toSearchExpression(TLModel, Expr)
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
@ServiceDependencies({
	// The operations required by TL-Script functions are resolved when the functions are built.
	CommandGroupRegistry.Module.class
})
@ServiceCategory.Of(ScriptingCategory.class)
public class SearchBuilder<C extends SearchBuilder.Config<?>> extends ConfiguredManagedClass<C>
		implements ExprVisitor<SearchExpression, TLModel, ConfigurationException>
{

	static final SearchExpression[] EMPTY_EXPR_ARRAY = new SearchExpression[0];

	/**
	 * Configuration options for {@link SearchBuilder}.
	 */
	public interface Config<I extends SearchBuilder<?>> extends ConfiguredManagedClass.Config<I> {

		/**
		 * Method plug-ins.
		 */
		@Name("methods")
		@Key(MethodBuilder.Config.NAME_ATTRIBUTE)
		List<MethodBuilder.Config<?>> getMethods();

		/**
		 * Resolvers for dynamically defined methods.
		 */
		@Name("method-resolvers")
		List<PolymorphicConfiguration<? extends MethodResolver>> getMethodResolvers();

		/**
		 * Representations of texts besides plain text that can be translated and localized.
		 *
		 * <p>
		 * The functions <code>translate()</code>, <code>internationalize()</code> and
		 * <code>localize()</code> process a value with the first entry that accepts it. A value that no
		 * entry accepts is processed as plain text.
		 * </p>
		 */
		@Name("text-kinds")
		@EntryTag("text-kind")
		List<PolymorphicConfiguration<? extends TextKind>> getTextKinds();

		/** @see #getRequiredOperations() */
		String REQUIRED_OPERATIONS = "required-operations";

		/**
		 * Functions that require another operation than the one they declare.
		 *
		 * <p>
		 * A function that reads the configuration of the application or has an effect outside of it
		 * declares the operation a user must hold on the security root to call it from a script
		 * evaluated with the access rights of that user. An entry gives a single function an
		 * operation of its own, so that a role can be granted this function without the other
		 * functions requiring the declared operation.
		 * </p>
		 *
		 * <p>
		 * An entry must name a function that exists and that either declares an operation or checks
		 * the access rights of the current user. An entry naming another function, or an operation
		 * that is no registered command group, is a configuration error.
		 * </p>
		 */
		@Name(REQUIRED_OPERATIONS)
		@Key(RequiredOperation.NAME_ATTRIBUTE)
		@EntryTag(RequiredOperation.TAG_NAME)
		List<RequiredOperation> getRequiredOperations();

	}

	/**
	 * Assignment of the operation a TL-Script function requires of its caller.
	 *
	 * @see Config#getRequiredOperations()
	 */
	public interface RequiredOperation extends NamedConfigMandatory {

		/** Tag name of an entry in {@link Config#getRequiredOperations()}. */
		String TAG_NAME = "function";

		/** @see #getOperation() */
		String OPERATION = "operation";

		/**
		 * The name of the TL-Script function.
		 */
		@Override
		String getName();

		/**
		 * The operation a user must hold on the security root to call the function from a script
		 * evaluated with the access rights of that user.
		 *
		 * <p>
		 * The value is the name of a command group that is declared as operation of the security
		 * root and granted to roles there. A user holding the operation the function declares
		 * keeps the function only, if the operation given here is declared to be implied by that
		 * operation.
		 * </p>
		 */
		@Name(OPERATION)
		@Mandatory
		String getOperation();

		/**
		 * @see #getOperation()
		 */
		void setOperation(String value);

	}

	private Map<String, MethodBuilder<?>> _builders = new HashMap<>();

	/**
	 * The ids of the operations {@link Config#getRequiredOperations() assigned} to functions, by
	 * the names of the functions.
	 */
	private final Map<String, String> _assignedOperations = new LinkedHashMap<>();

	private final TreeMaterializer _treeMaterializer;

	private List<MethodResolver> _resolvers;

	private final List<TextKind> _textKinds;

	/**
	 * Creates a {@link SearchBuilder} from configuration.
	 * 
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public SearchBuilder(InstantiationContext context, C config) {
		super(context, config);
		
		List<MethodResolver> resolvers = TypedConfiguration.getInstanceList(context, config.getMethodResolvers());
		_resolvers = resolvers;
		_textKinds = List.copyOf(TypedConfiguration.getInstanceList(context, config.getTextKinds()));

		Map<Object, Factory> factories = TreeMaterializer.buildFactoryMap(SearchExpressionFactory.class);
		
		for (MethodBuilder.Config<?> builderConfig : config.getMethods()) {
			createBuilder(context, builderConfig, factories);
		}

		/* Added Builder for DynamicGet and DynamicSet programmatically. These expressions are just
		 * a different implementation of "get" and "set" but need a builder. It is not configured
		 * because it is internal and must not be offered to the user when creating an expression
		 * within the application. */
		createBuilder(context, TypedConfiguration.newConfigItem(DynamicGet.Builder.Config.class), factories);
		createBuilder(context, TypedConfiguration.newConfigItem(DynamicSet.Builder.Config.class), factories);
		createBuilder(context, TypedConfiguration.newConfigItem(DynamicReferers.Builder.Config.class), factories);
		createBuilder(context, TypedConfiguration.newConfigItem(DynamicAll.Builder.Config.class), factories);
		createBuilder(context, TypedConfiguration.newConfigItem(DynamicInstanceOf.Builder.Config.class), factories);
		
		// Expressions, whose identifier is not their type.
		factories.put(Foreach.id(true),
			(type, children) -> SearchExpressionFactory.map((SearchExpression) children[0], (SearchExpression) children[1]));
		for (CompareKind kind : CompareKind.values()) {
			factories.put(kind, (type, children) -> SearchExpressionFactory.compareOp(kind,
				(SearchExpression) children[0], (SearchExpression) children[1]));
		}

		FactoryResolver factoryResolver = new FactoryResolver() {
			@Override
			public Factory getFactory(Object type) {
				Factory result = factories.get(type);
				if (result != null) {
					return result;
				}

				for (MethodResolver resolver : resolvers) {
					Factory dynamicFactory = resolver.getFactory(type);
					if (dynamicFactory != null) {
						return dynamicFactory;
					}
				}

				return null;
			}
		};

		_treeMaterializer = new TreeMaterializer(factoryResolver);

		for (RequiredOperation assignment : config.getRequiredOperations()) {
			String functionName = assignment.getName();
			String operationId = assignment.getOperation();
			if (StringServices.isEmpty(operationId)) {
				context.error("No operation is given for the TL-Script function '" + functionName + "' in '"
					+ Config.REQUIRED_OPERATIONS + "': the requirement of a function cannot be removed.");
				continue;
			}
			if (CommandGroupRegistry.resolve(operationId) == null) {
				context.error("The operation '" + operationId + "' assigned to the TL-Script function '"
					+ functionName + "' in '" + Config.REQUIRED_OPERATIONS + "' is no command group of the "
					+ CommandGroupRegistry.class.getSimpleName() + ".");
				continue;
			}
			_assignedOperations.put(functionName, operationId);
		}
		for (String problem : assignmentProblems()) {
			context.error(problem);
		}
	}

	/**
	 * The representations of texts besides plain text.
	 *
	 * @see Config#getTextKinds()
	 */
	public List<TextKind> getTextKinds() {
		return _textKinds;
	}

	/**
	 * The problems of the {@link Config#getRequiredOperations() assigned operations} with the
	 * functions that are available.
	 *
	 * <p>
	 * An assignment to an unknown function is no problem only, as long as a {@link MethodResolver}
	 * is {@link #isPending(MethodResolver) pending}: that resolver may define the function.
	 * </p>
	 */
	private List<String> assignmentProblems() {
		boolean complete = true;
		for (MethodResolver resolver : _resolvers) {
			complete &= !isPending(resolver);
		}
		return assignmentProblems(complete);
	}

	/**
	 * Whether the given resolver has not defined its functions, but will do so: the service
	 * {@link MethodResolver#getDefiningService() defining} them is not active and the application
	 * starts it.
	 *
	 * <p>
	 * Where no application has declared its services, services are started one by one, and any
	 * service may still be started.
	 * </p>
	 */
	private static boolean isPending(MethodResolver resolver) {
		if (resolver.isAvailable()) {
			return false;
		}
		BasicRuntimeModule<?> service = resolver.getDefiningService();
		if (service == null) {
			return true;
		}
		Set<BasicRuntimeModule<?>> applicationServices = ModuleUtil.INSTANCE.getApplicationServices();
		if (applicationServices == null) {
			return true;
		}
		for (BasicRuntimeModule<?> applicationService : applicationServices) {
			if (applicationService == service) {
				return true;
			}
			if (applicationService.isActive()) {
				continue;
			}
			for (BasicRuntimeModule<?> dependency : ModuleUtil.INSTANCE.getDependencies(applicationService)) {
				if (dependency == service) {
					return true;
				}
			}
		}
		return false;
	}

	/**
	 * The problems of the {@link Config#getRequiredOperations() assigned operations}.
	 *
	 * @param complete
	 *        Whether no further function will be defined, so that an assignment to an unknown
	 *        function is a problem.
	 */
	private List<String> assignmentProblems(boolean complete) {
		List<String> problems = new ArrayList<>();
		for (String functionName : _assignedOperations.keySet()) {
			MethodBuilder<?> builder = getBuilder(functionName);
			if (builder == null) {
				if (complete) {
					problems.add("There is no TL-Script function '" + functionName
						+ "' an operation is assigned to in '" + Config.REQUIRED_OPERATIONS + "'.");
				}
				continue;
			}
			if (builder.getDeclaredOperation() == null && !checksOperation(builder)) {
				problems.add("The TL-Script function '" + functionName + "' an operation is assigned to in '"
					+ Config.REQUIRED_OPERATIONS + "' cannot require an operation: it is no "
					+ GenericMethodWithSecurity.class.getSimpleName() + ".");
			}
		}
		addAliasProblems(problems);
		return problems;
	}

	/**
	 * Reports functions that are built by the same {@link MethodBuilder} class without an
	 * {@link MethodBuilder#getId() identifier} of their own, but are assigned different operations.
	 *
	 * <p>
	 * A call of such a function may be rebuilt under the name of the other one when its expression
	 * is transformed, so both names must require the same operation.
	 * </p>
	 */
	private void addAliasProblems(List<String> problems) {
		Map<Class<?>, String> nameByExpressionType = new HashMap<>();
		for (Entry<String, MethodBuilder<?>> entry : new TreeMap<>(_builders).entrySet()) {
			MethodBuilder<?> builder = entry.getValue();
			if (builder.getId() != null) {
				continue;
			}
			String name = entry.getKey();
			Class<?> expressionType = builder.getExpressionType();
			String other = nameByExpressionType.putIfAbsent(expressionType, name);
			if (other == null) {
				continue;
			}
			if (!Objects.equals(_assignedOperations.get(name), _assignedOperations.get(other))) {
				problems.add("The TL-Script functions '" + other + "' and '" + name
					+ "' share their implementation and must be assigned the same operation in '"
					+ Config.REQUIRED_OPERATIONS + "'.");
			}
		}
	}

	/**
	 * Whether the function of the given builder checks the operation it requires.
	 */
	private static boolean checksOperation(MethodBuilder<?> builder) {
		Class<?> expressionType = builder.getExpressionType();
		return GenericMethodWithSecurity.class.isAssignableFrom(expressionType);
	}

	/**
	 * Checks the {@link Config#getRequiredOperations() assigned operations} once more when all
	 * services of the application are started: an assignment to a function that is unknown then is
	 * reported, whatever became of the resolvers that were expected to define it.
	 */
	private final Runnable _finalCheck = new Runnable() {
		@Override
		public void run() {
			List<String> problems = assignmentProblems(true);
			if (!problems.isEmpty()) {
				throw new ConfigurationError(String.join(" ", problems));
			}
		}

		@Override
		public String toString() {
			return "Check of '" + Config.REQUIRED_OPERATIONS + "' of " + SearchBuilder.class.getName();
		}
	};

	@Override
	protected void startUp() {
		super.startUp();
		if (!_assignedOperations.isEmpty() && ModuleUtil.INSTANCE.getApplicationServices() != null) {
			ModuleUtil.INSTANCE.whenRunning(_finalCheck);
		}
	}

	@Override
	protected void shutDown() {
		ModuleUtil.INSTANCE.cancelWhenRunning(_finalCheck);
		super.shutDown();
	}

	/**
	 * Checks the {@link Config#getRequiredOperations() assigned operations} against the functions
	 * that are available.
	 *
	 * <p>
	 * A {@link MethodResolver} whose functions become {@link MethodResolver#isAvailable()
	 * available} after this service has started calls this method when it has defined its
	 * functions.
	 * </p>
	 *
	 * @throws ConfigurationError
	 *         If an operation is assigned to a function that does not exist, or to one that cannot
	 *         require an operation.
	 */
	public void checkRequiredOperations() {
		List<String> problems = assignmentProblems();
		if (!problems.isEmpty()) {
			throw new ConfigurationError(String.join(" ", problems));
		}
	}

	/**
	 * The id of the operation the function with the given name requires of its caller.
	 *
	 * <p>
	 * This is the operation {@link Config#getRequiredOperations() assigned} to the function in the
	 * configuration, or else the one the function {@link MethodBuilder#getDeclaredOperation()
	 * declares}.
	 * </p>
	 *
	 * @param functionName
	 *        The name of a TL-Script function.
	 * @return The {@link BoundCommandGroup#getID() id} of the required operation, or
	 *         <code>null</code>, if the function is open to every user or does not exist.
	 */
	public String getRequiredOperation(String functionName) {
		MethodBuilder<?> builder = getBuilder(functionName);
		if (builder == null) {
			return null;
		}
		return getRequiredOperation(functionName, builder.getDeclaredOperation());
	}

	/**
	 * The id of the operation the function with the given name requires of its caller.
	 *
	 * @param functionName
	 *        The name of a TL-Script function.
	 * @param declaredOperation
	 *        The id of the operation the function declares, or <code>null</code>.
	 * @return The id of the operation {@link Config#getRequiredOperations() assigned} to the
	 *         function, or else the declared one.
	 */
	public String getRequiredOperation(String functionName, String declaredOperation) {
		String assigned = _assignedOperations.get(functionName);
		return assigned != null ? assigned : declaredOperation;
	}

	/**
	 * The id of the operation the function with the given name requires of its caller in the
	 * running application.
	 *
	 * @param functionName
	 *        The name of a TL-Script function.
	 * @param declaredOperation
	 *        The id of the operation the function declares, or <code>null</code>.
	 * @return The id of the operation {@link Config#getRequiredOperations() assigned} to the
	 *         function, or else the declared one.
	 *
	 * @see #getRequiredOperation(String, String)
	 */
	public static String requiredOperation(String functionName, String declaredOperation) {
		if (!Module.INSTANCE.isActive()) {
			return declaredOperation;
		}
		return getInstance().getRequiredOperation(functionName, declaredOperation);
	}

	private void createBuilder(InstantiationContext context, MethodBuilder.Config<?> builderConfig,
			Map<Object, Factory> factories) {
		MethodBuilder<?> builder = context.getInstance(builderConfig);
		String declaredOperation = builder.getDeclaredOperation();
		if (declaredOperation != null) {
			// An unknown operation is a configuration error.
			FunctionOperations.resolve(builderConfig.getName(), declaredOperation);
		}
		_builders.put(builderConfig.getName(), builder);
		
		Object id = builder.getId();
		if (id != null) {
			factories.put(id, new BuilderFactory(builder));
		} else {
			Class<?> binding = builder.getExpressionType();
			if (!Modifier.isAbstract(binding.getModifiers())) {
				factories.put(binding, new BuilderFactory(builder));
			}
		}
	}

	/**
	 * The list of all defined function names.
	 */
	public List<String> getMethodNames() {
		List<String> result = internalMethodNames();
		for (MethodResolver resolver : _resolvers) {
			result.addAll(resolver.getMethodNames());
		}
		return result;
	}

	/**
	 * The functions that require an operation of their caller, with that operation.
	 *
	 * <p>
	 * A function is listed, if a script evaluated with the access rights of the current user may
	 * call it only for a user holding the operation on the security root, see
	 * {@link #getRequiredOperation(String)}.
	 * </p>
	 *
	 * @return The required operations by the names of the functions, in the order of the names.
	 */
	public SortedMap<String, BoundCommandGroup> getRequiredOperations() {
		SortedMap<String, BoundCommandGroup> result = new TreeMap<>();
		for (String name : getMethodNames()) {
			String requiredOperation = getRequiredOperation(name);
			if (requiredOperation != null) {
				result.put(name, FunctionOperations.resolve(name, requiredOperation));
			}
		}
		return result;
	}

	private List<String> internalMethodNames() {
		return getConfig().getMethods()
			.stream()
			.map(NamedConfiguration::getName)
			.collect(Collectors.toList());
	}

	/**
	 * Retrieved the documentation for the given method with the given function. The returned value
	 * is an HTML snipplet describing the function and its parameters.
	 * 
	 * <p>
	 * The documentation of a function {@link #getRequiredOperation(String) requiring an operation}
	 * ends with a paragraph naming that operation, whatever defines the function and its
	 * documentation.
	 * </p>
	 * 
	 * @param context
	 *        Rendering context.
	 * @param functionName
	 *        Name of the function to get documentation for.
	 * 
	 * @return Documentation for the specified function, if any, regardless of whether there is no
	 *         function with that name or the function exists but has no documentation.
	 */
	public Optional<String> getDocumentation(DisplayContext context, String functionName) {
		Optional<String> documentation = declaredDocumentation(context, functionName);
		String requiredOperation = getRequiredOperation(functionName);
		if (requiredOperation == null) {
			return documentation;
		}
		return Optional.of(withRequiredOperation(context, documentation.orElse(null), requiredOperation));
	}

	private Optional<String> declaredDocumentation(DisplayContext context, String functionName) {
		Optional<String> documentation = internalDocumentation(context, functionName);
		if (documentation.isPresent()) {
			return documentation;
		}
		for (MethodResolver resolver : _resolvers) {
			documentation = resolver.getDocumentation(context, functionName);
			if (documentation.isPresent()) {
				return documentation;
			}
		}

		return documentation;
	}

	/**
	 * The given documentation of a function, completed by a paragraph naming the operation the
	 * function requires.
	 *
	 * @param documentation
	 *        The documentation of the function, <code>null</code> for a function without one.
	 * @param requiredOperation
	 *        The id of the operation, see {@link #getRequiredOperation(String)}.
	 */
	private static String withRequiredOperation(DisplayContext context, String documentation,
			String requiredOperation) {
		Resources resources = context.getResources();
		String operationLabel = resources.getString(
			com.top_logic.tool.boundsec.simple.I18NConstants.COMMAND_GROUP_NAMES.key(requiredOperation));
		StringWriter requirement = new StringWriter();
		try (TagWriter out = new TagWriter(requirement)) {
			out.beginTag(PARAGRAPH);
			out.writeText(resources.getString(I18NConstants.REQUIRES_OPERATION__OPERATION.fill(operationLabel)));
			out.endTag(PARAGRAPH);
		} catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
		String container = "</" + DIV + ">";
		if (documentation != null && documentation.endsWith(container)) {
			// Inside the element enclosing the documentation, which carries its style.
			return documentation.substring(0, documentation.length() - container.length()) + requirement
				+ container;
		}
		StringWriter result = new StringWriter();
		try (TagWriter out = new TagWriter(result)) {
			if (documentation != null) {
				out.writeContent(documentation);
			}
			out.beginTag(DIV, CLASS_ATTR, DocumentationConstants.DOCUMENTATION_CSS_CLASS);
			out.writeContent(requirement.toString());
			out.endTag(DIV);
		} catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
		return result.toString();
	}

	private Optional<String> internalDocumentation(DisplayContext context, String method) {
		String language = context.getResources().getLocale().getLanguage();
		Page page = HelpPageIndex.getPage(language, method);
		if (page != null) {
			try {
				StringWriter out = new StringWriter();
				try (TagWriter writer = new TagWriter(out)) {
					writeDocumentation(writer, page);
				}
				return Optional.of(out.toString());
			} catch (IOException ex) {
				throw new UncheckedIOException(ex);
			}
		}
		return Optional.empty();
	}

	@SuppressWarnings("deprecation")
	private void writeDocumentation(TagWriter out, Page page) throws IOException {
		out.beginTag(DIV, CLASS_ATTR, DocumentationConstants.DOCUMENTATION_CSS_CLASS);

		out.beginTag(H2);
		out.writeText(page.getTitle());
		out.endTag(H2);

		Path content = page.getContent();
		Document document;
		try (InputStream in = Files.newInputStream(content)) {
			document = Jsoup.parse(in, StringServices.UTF8, content.toUri().toString());
		}
		// content is valid as Jsoup generates it.
		out.writeContent(document.body().html());

		out.endTag(DIV);
	}

	/**
	 * Function name defining a {@link Recursion}.
	 */
	public static final String RECURSION_FUN = "recursion";

	@Override
	public SearchExpression visit(Wrapped expr, TLModel arg) throws ConfigurationException {
		return descend(expr.getExpr(), arg);
	}

	@Override
	public SearchExpression visit(And expr, TLModel arg) throws ConfigurationException {
		SearchExpression result = null;
		for (Expr operand : expr.getOperands()) {
			if (result == null) {
				result = descend(operand, arg);
			} else {
				result = and(result, descend(operand, arg));
			}
		}
		if (result == null) {
			return trueLiteral();
		} else {
			return result;
		}
	}

	@Override
	public SearchExpression visit(Or expr, TLModel arg) throws ConfigurationException {
		SearchExpression result = null;
		for (Expr operand : expr.getOperands()) {
			if (result == null) {
				result = descend(operand, arg);
			} else {
				result = or(result, descend(operand, arg));
			}
		}
		if (result == null) {
			return falseLiteral();
		} else {
			return result;
		}
	}

	@Override
	public SearchExpression visit(Add expr, TLModel arg) throws ConfigurationException {
		return add(descendLeft(expr, arg), descendRight(expr, arg));
	}

	@Override
	public SearchExpression visit(Sub expr, TLModel arg) throws ConfigurationException {
		return sub(descendLeft(expr, arg), descendRight(expr, arg));
	}

	@Override
	public SearchExpression visit(Mul expr, TLModel arg) throws ConfigurationException {
		return mul(descendLeft(expr, arg), descendRight(expr, arg));
	}

	@Override
	public SearchExpression visit(Div expr, TLModel arg) throws ConfigurationException {
		return div(descendLeft(expr, arg), descendRight(expr, arg));
	}

	@Override
	public SearchExpression visit(Mod expr, TLModel arg) throws ConfigurationException {
		return mod(descendLeft(expr, arg), descendRight(expr, arg));
	}

	private SearchExpression descendLeft(Operation expr, TLModel arg) throws ConfigurationException {
		return descend(expr.getOperands().get(0), arg);
	}

	private SearchExpression descendRight(Operation expr, TLModel arg) throws ConfigurationException {
		return descend(expr.getOperands().get(1), arg);
	}

	@Override
	public SearchExpression visit(Not expr, TLModel arg) throws ConfigurationException {
		return not(descend(expr.getExpr(), arg));
	}

	@Override
	public SearchExpression visit(Eq expr, TLModel arg) throws ConfigurationException {
		return isEqual(descend(expr.getOperands().get(0), arg), descend(expr.getOperands().get(1), arg));
	}

	@Override
	public SearchExpression visit(StringLiteral expr, TLModel arg) throws ConfigurationException {
		return literal(expr.getValue());
	}

	@Override
	public SearchExpression visit(Html expr, TLModel arg) throws ConfigurationException {
		SearchExpression[] contents = new SearchExpression[expr.getContents().size()];
		int idx = 0;
		for (HtmlContent content : expr.getContents()) {
			contents[idx++] = content.visit(this, arg);
		}
		return html(contents);
	}

	@Override
	public SearchExpression visit(StartTag node, TLModel arg) throws ConfigurationException {
		AttributeMacro[] attributes = new AttributeMacro[node.getAttributes().size()];
		int idx = 0;
		for (Attribute attr : node.getAttributes()) {
			attributes[idx++] = (AttributeMacro) descend(attr, arg);
		}
		return SearchExpressionFactory.tag(node.getTag(), node.isEmpty(), attributes);
	}

	@Override
	public SearchExpression visit(Attribute expr, TLModel arg) throws ConfigurationException {
		return SearchExpressionFactory.attr(expr.getName(), expr.getValue().visit(this, arg));
	}

	@Override
	public SearchExpression visit(EndTag node, TLModel arg) throws ConfigurationException {
		return SearchExpressions.endTag(node.getTag());
	}

	@Override
	public SearchExpression visit(EmbeddedExpression node, TLModel arg) throws ConfigurationException {
		return node.getExpr().visit(this, arg);
	}

	@Override
	public SearchExpression visit(TextContent node, TLModel arg) throws ConfigurationException {
		return SearchExpressions.text(node.getValue());
	}

	@Override
	public SearchExpression visit(AttributeContents value, TLModel arg) throws ConfigurationException {
		SearchExpression[] contents = new SearchExpression[value.getValues().size()];
		int idx = 0;
		for (AttributeContent content : value.getValues()) {
			contents[idx++] = content.visit(this, arg);
		}
		return SearchExpressionFactory.html(contents);
	}

	@Override
	public SearchExpression visit(ResKeyReference expr, TLModel arg) throws ConfigurationException {
		return literal(ResKey.internalModel(expr.getKey()));
	}

	@Override
	public SearchExpression visit(ResKeyLiteral expr, TLModel arg) throws ConfigurationException {
		Builder builder = ResKey.builder(expr.getKey());
		fillLiteralBuilder(builder, expr);
		return literal(builder.build());
	}

	private void fillLiteralBuilder(Builder builder, ResKeyLiteral expr) {
		for (LangStringConfig translation : expr.getValues().values()) {
			builder.add(translation.getLang(), translation.getText());
		}
		for (Entry<String, ResKeyLiteral> suffixes : expr.getSuffixes().entrySet()) {
			Builder suffixBuilder = builder.suffix(suffixes.getKey());
			fillLiteralBuilder(suffixBuilder, suffixes.getValue());
		}
	}

	@Override
	public SearchExpression visit(NumberLiteral expr, TLModel arg) throws ConfigurationException {
		return literal(SearchExpression.toNumber(expr.getValue()));
	}

	@Override
	public SearchExpression visit(ModuleLiteral expr, TLModel arg) throws ConfigurationException {
		return literal(resolveModule(expr, arg));
	}

	@Override
	public SearchExpression visit(SingletonLiteral expr, TLModel arg) throws ConfigurationException {
		return literal(resolveSingleton(expr, arg));
	}

	@Override
	public SearchExpression visit(TypeLiteral expr, TLModel arg) throws ConfigurationException {
		return literal(resolveType(expr, arg));
	}

	@Override
	public SearchExpression visit(PartLiteral expr, TLModel arg) throws ConfigurationException {
		return literal(resolvePart(expr, arg));
	}

	@Override
	public SearchExpression visit(Var expr, TLModel arg) throws ConfigurationException {
		return var(expr.getName());
	}

	@Override
	public SearchExpression visit(Define expr, TLModel arg) throws ConfigurationException {
		return lambda(expr.getName(), descend(expr.getExpr(), arg));
	}

	@Override
	public SearchExpression visit(Apply expr, TLModel arg) throws ConfigurationException {
		return call(descend(expr.getFun(), arg), descend(expr.getArg(), arg));
	}

	@Override
	public SearchExpression visit(At expr, TLModel arg) throws ConfigurationException {
		return at(descend(expr.getSelf(), arg), descend(expr.getIndex(), arg));
	}

	@Override
	public SearchExpression visit(Assign expr, TLModel arg) throws ConfigurationException {
		return descend(expr.getExpr(), arg);
	}

	@Override
	public SearchExpression visit(Block expr, TLModel arg) throws ConfigurationException {
		List<Expr> contents = expr.getContents();
		return nestAssigns(contents, 0, contents.size(), arg);
	}

	private SearchExpression nestAssigns(List<Expr> contents, int start, int stop, TLModel arg)
			throws ConfigurationException {
		List<SearchExpression> result = new ArrayList<>();
		for (int n = start; n < stop; n++) {
			Expr expr = contents.get(n);
			if (expr instanceof Assign) {
				Assign assign = (Assign) expr;

				SearchExpression body = nestAssigns(contents, n + 1, stop, arg);
				result.add(let(assign.getName(), descend(assign.getExpr(), arg), body));
				break;
			} else {
				result.add(descend(expr, arg));
			}
		}
		return toBlock(result);
	}

	private SearchExpression toBlock(List<SearchExpression> result) {
		if (result.size() == 1) {
			return result.get(0);
		}
		return block(result.toArray(EMPTY_EXPR_ARRAY));
	}

	@Override
	public SearchExpression visit(Cmp expr, TLModel arg) throws ConfigurationException {
		List<Expr> operands = expr.getOperands();
		if (operands.size() != 2) {
			throw error(I18NConstants.ERROR_WRONG_OPERANDS_COUNT__NUMBER_EXPR.fill(operands.size(),
				ExprPrinter.toString(expr)));
		}
		return compareOp(expr.getKind(), descend(operands.get(0), arg), descend(operands.get(1), arg));
	}

	@Override
	public SearchExpression visit(Access expr, TLModel arg) throws ConfigurationException {
		SearchExpression self = descend(expr.getExpr(), arg);

		Method method = expr.getMethod();
		Argument[] args = descendArgs(self, method.getArgs(), arg);

		MethodBuilder<?> builder = getBuilder(method);
		return builder.build(method, args);
	}

	@Override
	public SearchExpression visit(Chain expr, TLModel arg) throws ConfigurationException {
		SearchExpression self = descend(expr.getExpr(), arg);

		Object anonymous = new NamedConstant("<chainvar>");

		Method method = expr.getMethod();
		Argument[] args = descendArgs(var(anonymous), method.getArgs(), arg);

		MethodBuilder<?> builder = getBuilder(method);
		return call(lambda(anonymous, block(builder.build(method, args), var(anonymous))), self);
	}

	@Override
	public SearchExpression visit(Method expr, TLModel arg) throws ConfigurationException {
		Method method = expr;
		Argument[] args = descendArgs(method.getArgs(), arg);

		MethodBuilder<?> builder = getBuilder(method);
		return builder.build(method, args);
	}

	private ConfigurationException error(ResKey message) throws ConfigurationException {
		throw new ConfigurationException(message);
	}

	private MethodBuilder<?> getBuilder(Method expr) throws ConfigurationException {
		String methodName = expr.getName();
		MethodBuilder<?> builder = getBuilder(methodName);
		if (builder == null) {
			throw error(I18NConstants.ERROR_UNKNOWN_METHOD__NAME_EXPR.fill(methodName, ExprPrinter.toString(expr)));
		}
		return builder;
	}

	/**
	 * The {@link MethodBuilder} for the given method name, or <code>null</code> if no such method
	 * is defined.
	 */
	public MethodBuilder<?> getBuilder(String methodName) {
		MethodBuilder<?> result = _builders.get(methodName);

		if (result != null) {
			return result;
		}

		return getDynamicBuilder(methodName);
	}

	private MethodBuilder<?> getDynamicBuilder(String methodName) {
		for (MethodResolver resolver : _resolvers) {
			MethodBuilder<?> result = resolver.getMethodBuilder(methodName);
			if (result != null) {
				return result;
			}
		}

		// Not found.
		return null;
	}

	@Override
	public SearchExpression visit(Null expr, TLModel arg) throws ConfigurationException {
		return literal(null);
	}

	@Override
	public SearchExpression visit(True expr, TLModel arg) throws ConfigurationException {
		return trueLiteral();
	}

	private SearchExpression trueLiteral() {
		return literal(Boolean.TRUE);
	}

	@Override
	public SearchExpression visit(False expr, TLModel arg) throws ConfigurationException {
		return falseLiteral();
	}

	private SearchExpression falseLiteral() {
		return literal(Boolean.FALSE);
	}

	private Object resolveModule(ModuleLiteral expr, TLModel arg) {
		return TLModelUtil.findModule(arg, expr.getName());
	}

	private Object resolveSingleton(SingletonLiteral expr, TLModel arg) {
		return TLModelUtil.findSingleton(TLModelUtil.findModule(arg, expr.getModule()), expr.getName());
	}

	private TLType resolveType(Expr expr, TLModel arg) throws ConfigurationException {
		if (expr instanceof TypeLiteral) {
			TypeLiteral literal = (TypeLiteral) expr;
			return TLModelUtil.findType(arg, literal.getModule() + ":" + literal.getName());
		}
		throw error(I18NConstants.ERROR_TYPE_LITERAL_EXPECTED__EXPR.fill(ExprPrinter.toString(expr)));
	}

	private <T extends TLTypePart> T resolvePart(Expr expr, TLModel arg) throws ConfigurationException {
		if (expr instanceof PartLiteral) {
			PartLiteral literal = (PartLiteral) expr;
			String moduleName = literal.getModule();
			String typeName = literal.getType();
			String partName = literal.getName();
			return TLModelUtil.findPart(arg, moduleName, typeName, partName);
		}
		throw error(I18NConstants.ERROR_PART_LITERAL_EXPECTED__EXPR.fill(ExprPrinter.toString(expr)));
	}

	private SearchExpression descend(Expr expr, TLModel arg) throws ConfigurationException {
		return expr.visit(this, arg);
	}

	private Argument descend(Arg argument, TLModel arg) throws ConfigurationException {
		return new Argument(argument.getName(), argument.getValue().visit(this, arg));
	}

	private Argument[] descendArgs(SearchExpression self, List<Arg> args, TLModel arg) throws ConfigurationException {
		Argument[] result = new Argument[args.size() + 1];
		result[0] = new Argument(null, self);
		for (int n = 0, cnt = args.size(); n < cnt; n++) {
			result[n + 1] = descend(args.get(n), arg);
		}
		return result;
	}

	private Argument[] descendArgs(List<Arg> args, TLModel arg) throws ConfigurationException {
		Argument[] result = new Argument[args.size()];
		for (int n = 0, cnt = args.size(); n < cnt; n++) {
			result[n] = descend(args.get(n), arg);
		}
		return result;
	}

	/**
	 * Convenience method for converting an {@link Expr} configuration to an operational
	 * {@link SearchExpression}.
	 */
	public static SearchExpression toSearchExpression(TLModel model, Expr expr) {
		SearchExpression search;
		try {
			search = expr.visit(getInstance(), model);
		} catch (ConfigurationException ex) {
			throw new ConfigurationError(ex);
		}
		return search;
	}

	/**
	 * The {@link TreeMaterializer} for transforming {@link SearchExpression} trees.
	 */
	public TreeMaterializer getTreeMaterializer() {
		return _treeMaterializer;
	}

	/**
	 * Singleton instance of this service.
	 */
	public static SearchBuilder<?> getInstance() {
		return Module.INSTANCE.getImplementationInstance();
	}

	/**
	 * Factory that bases on a {@link MethodBuilder}.
	 * 
	 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
	 */
	public static final class BuilderFactory implements Factory {
	
		private final MethodBuilder<?> _builder;
	
		/** 
		 * Creates a {@link BuilderFactory}.
		 */
		public BuilderFactory(MethodBuilder<?> builder) {
			_builder = builder;
		}
	
		@Override
		public Object create(Object type, Object[] children) {
			int argCnt = children.length;
			SearchExpression[] args = new SearchExpression[argCnt];
			copy(children, 0, args, 0, argCnt);
			try {
				return _builder.build(null, args);
			} catch (ConfigurationException ex) {
				throw new ConfigurationError(ex);
			}
		}
	
		private void copy(Object[] result, int fromIndex, SearchExpression[] target, int toIndex, int length) {
			for (int n = 0; n < length; n++) {
				target[toIndex + n] = asExpr(result[fromIndex + n]);
			}
		}

		private SearchExpression asExpr(Object object) {
			if (object instanceof SearchExpression) {
				return (SearchExpression) object;
			} else {
				return literal(object);
			}
		}

		@Override
		public String toString() {
			return "Factory(" + _builder.getClass().getName() + ")";
		}
	}

	/**
	 * Singleton reference for {@link SearchBuilder}.
	 */
	public static final class Module extends TypedRuntimeModule<SearchBuilder<?>> {

		/**
		 * Singleton {@link SearchBuilder.Module} instance.
		 */
		public static final Module INSTANCE = new Module();

		private Module() {
			// Singleton constructor.
		}

		@Override
		public Class<SearchBuilder<?>> getImplementation() {
			@SuppressWarnings({ "unchecked", "rawtypes" })
			Class<SearchBuilder<?>> result = (Class) SearchBuilder.class;
			return result;
		}

	}

}
