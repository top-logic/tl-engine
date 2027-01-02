/*
 * SPDX-FileCopyrightText: 2018 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.query;

import java.util.List;

import com.top_logic.basic.annotation.FrameworkInternal;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.layout.DisplayContext;
import com.top_logic.model.TLModel;
import com.top_logic.model.TLType;
import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.ReadDenied;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.SecurityFilterReport;
import com.top_logic.model.search.expr.compile.SearchExpressionCompiler;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.config.dom.Expr.Define;
import com.top_logic.model.search.expr.interpreter.DefResolver;
import com.top_logic.model.search.expr.interpreter.TypeResolver;
import com.top_logic.model.security.DiscoverRight;
import com.top_logic.util.model.ModelService;

/**
 * Execution of a configurable {@link Expr search expression}.
 *
 * <p>
 * A {@link QueryExecutor} is the interface through which an application executes a
 * <i>TL-Script</i>. It therefore secures the result of an execution: unless the security is
 * {@link #disableSecurity() switched off}, objects that the current user is not allowed to discover
 * are removed from the result, see {@link #executeWith(EvalContext, Args)}. A
 * {@link SecurityFilterReport} attached to the {@link EvalContext} of the execution tells the caller
 * what that filter removed.
 * </p>
 *
 * <p>
 * Within a secured expression, every object source delivers only discoverable objects as well: the
 * value of a reference access ({@code get()}, attribute navigation, see
 * {@link com.top_logic.model.search.expr.AccessLike}), the referers of an object, the instances of
 * a type and the results of functions. Discovering an object does not make its attributes
 * readable: reading an attribute is denied by the access check of the attribute access itself,
 * unless the user holds the read right on it.
 * </p>
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public abstract class QueryExecutor {

	private boolean _securityEnabled = true;

	/**
	 * Creates a {@link QueryExecutor} from the textual XML representation of a search expression.
	 * 
	 * @param expr
	 *        The textual XML representation of the search, or <code>null</code>.
	 * @return The {@link QueryExecutor} that can execute the search, or <code>null</code>, if the
	 *         argument was null.
	 * 
	 * @see #compile(Expr)
	 */
	public static QueryExecutor compileOptional(Expr expr) {
		if (expr == null) {
			return null;
		}
		return compile(expr);
	}
	
	/**
	 * Creates a {@link QueryExecutor} from the textual XML representation of a search expression.
	 * 
	 * @param kb
	 *        The {@link KnowledgeBase} to execute in.
	 * @param model
	 *        The {@link TLModel} the given search is formulated in.
	 * @param expr
	 *        The textual XML representation of the search, or <code>null</code>.
	 * @return The {@link QueryExecutor} that can execute the search, or <code>null</code>, if the
	 *         argument was null.
	 * 
	 * @see #compile(KnowledgeBase, TLModel, SearchExpression)
	 */
	public static QueryExecutor compileOptional(KnowledgeBase kb, TLModel model, Expr expr) {
		if (expr == null) {
			return null;
		}
		return compile(kb, model, expr);
	}

	/**
	 * Creates a {@link QueryExecutor} from the textual XML representation of a search expression.
	 * 
	 * @param expr
	 *        The textual XML representation of the search.
	 * @return The {@link QueryExecutor} that can execute the search, see
	 *         {@link #executeWith(DisplayContext, TagWriter, Args)}.
	 * 
	 * @see #compile(KnowledgeBase, TLModel, SearchExpression)
	 */
	public static QueryExecutor compile(Expr expr) {
		if (PersistencyLayer.Module.INSTANCE.isActive() && ModelService.Module.INSTANCE.isActive()) {
			return compile(kb(), model(), expr);
		} else {
			return new DeferredQueryExecutor(expr);
		}
	}

	/**
	 * Creates a {@link QueryExecutor} for an expression with implicitly defined variables.
	 *
	 * <p>
	 * The expression uses the given variable names without declaring them. The resulting
	 * {@link QueryExecutor} takes the values of the variables as leading positional arguments in
	 * the order of the given names, see {@link Define#withVariables(List, Expr)}. Arguments
	 * following the variable values are passed to the expression itself.
	 * </p>
	 *
	 * @param expr
	 *        The expression using the variables.
	 * @param variables
	 *        The names of the implicitly defined variables in the order of their values in the
	 *        argument list. With an empty list, this is the same as {@link #compile(Expr)}.
	 * @return The {@link QueryExecutor} that can execute the expression, see
	 *         {@link #executeWith(Args)}.
	 */
	public static QueryExecutor compile(Expr expr, List<String> variables) {
		return compile(Define.withVariables(variables, expr));
	}

	/**
	 * Creates a {@link QueryExecutor} for an optional expression with implicitly defined
	 * variables.
	 *
	 * @param expr
	 *        The expression using the variables, or <code>null</code>.
	 * @param variables
	 *        See {@link #compile(Expr, List)}.
	 * @return The {@link QueryExecutor} that can execute the expression, or <code>null</code>, if
	 *         the expression was <code>null</code>.
	 *
	 * @see #compile(Expr, List)
	 */
	public static QueryExecutor compileOptional(Expr expr, List<String> variables) {
		if (expr == null) {
			return null;
		}
		return compile(expr, variables);
	}

	/**
	 * Creates a {@link QueryExecutor} from the textual XML representation of a search expression.
	 *
	 * @param kb
	 *        The {@link KnowledgeBase} to execute in.
	 * @param model
	 *        The {@link TLModel} the given search is formulated in.
	 * @param expr
	 *        The textual XML representation of the search.
	 * @return The {@link QueryExecutor} that can execute the search, see
	 *         {@link #executeWith(DisplayContext, TagWriter, Args)}.
	 * 
	 * @see #compile(KnowledgeBase, TLModel, SearchExpression)
	 */
	public static QueryExecutor compile(KnowledgeBase kb, TLModel model, Expr expr) {
		return compile(kb, model, SearchBuilder.toSearchExpression(model, expr));
	}

	/**
	 * Creates a {@link QueryExecutor} for a search expression.
	 * <p>
	 * Uses the default {@link KnowledgeBase} and {@link TLModel}.
	 * </p>
	 * 
	 * @param expr
	 *        The search expression to execute.
	 * @return The {@link QueryExecutor} that can execute the search, see
	 *         {@link #executeWith(DisplayContext, TagWriter, Args)}.
	 * 
	 * @see #compile(KnowledgeBase, TLModel, SearchExpression)
	 */
	public static QueryExecutor compile(SearchExpression expr) {
		return compile(kb(), model(), expr);
	}

	/**
	 * Creates a {@link QueryExecutor} for a search expression.
	 *
	 * <p>
	 * The result can be kept and executed any number of times: after a change of the model, it compiles
	 * the expression again.
	 * </p>
	 * 
	 * @param kb
	 *        The {@link KnowledgeBase} to execute in.
	 * @param expr
	 *        The search expression to execute.
	 * @return The {@link QueryExecutor} that can execute the search, see
	 *         {@link #executeWith(DisplayContext, TagWriter, Args)}.
	 */
	public static QueryExecutor compile(KnowledgeBase kb, TLModel model, SearchExpression expr) {
		return new CompiledQueryExecutor(kb, model, expr);
	}

	/**
	 * Creates a {@link SearchExpression} from the textual XML representation of a search
	 * expression.
	 * 
	 * @param expr
	 *        The textual XML representation of the search, or <code>null</code>.
	 * @return The {@link SearchExpression} for the given {@link Expr} , or <code>null</code>, if
	 *         the argument was null.
	 * 
	 * @see #compileExpr(Expr)
	 */
	public static SearchExpression compileExprOptional(Expr expr) {
		if (expr == null) {
			return null;
		}
		return compileExpr(expr);
	}

	/**
	 * Builds and optimizes a {@link SearchExpression} from the given {@link Expr}.
	 */
	public static SearchExpression compileExpr(Expr expr) {
		return compileExpr(model(), expr);
	}

	/**
	 * Builds and optimizes a {@link SearchExpression} from the given {@link Expr}.
	 */
	public static SearchExpression compileExpr(TLModel model, Expr expr) {
		return compileExpr(kb(), model, expr);
	}

	/**
	 * Builds and optimizes a {@link SearchExpression} from the given {@link Expr}.
	 */
	public static SearchExpression compileExpr(KnowledgeBase kb, TLModel model, Expr expr) {
		return compileExpr(kb, model, SearchBuilder.toSearchExpression(model, expr));
	}

	/**
	 * Optimizes the given {@link SearchExpression}.
	 */
	public static SearchExpression compileExpr(SearchExpression expr) {
		return compileExpr(kb(), model(), expr);
	}

	/**
	 * Optimizes the given {@link SearchExpression}.
	 *
	 * <p>
	 * The result is only valid until the model changes. An expression that is kept must be executed by a
	 * {@link QueryExecutor}, see {@link #compile(KnowledgeBase, TLModel, SearchExpression)}.
	 * </p>
	 */
	public static SearchExpression compileExpr(KnowledgeBase kb, TLModel model, SearchExpression expr) {
		return compileBound(kb, resolve(expr));
	}

	/**
	 * Optimizes the given expression with {@link #resolve(SearchExpression) bound variables}.
	 */
	static SearchExpression compileBound(KnowledgeBase kb, SearchExpression expr) {
		return compiler(kb).compile(expr);
	}

	private static SearchExpressionCompiler compiler(KnowledgeBase kb) {
		return new SearchExpressionCompiler(kb.getMORepository());
	}

	/**
	 * Creates a {@link QueryExecutor} for interpreting a search expression.
	 * 
	 * @param knowledgeBase
	 *        The {@link KnowledgeBase} for which the {@link SearchExpression} was compiled. Is
	 *        allowed to be null, if the {@link SearchExpression} won't use the
	 *        {@link KnowledgeBase}.
	 * @param model
	 *        The model of the data on which the search is performed.
	 * @param expr
	 *        The search expression to execute.
	 * @return The {@link QueryExecutor} that can execute the search, see
	 *         {@link #executeWith(DisplayContext, TagWriter, Args)}.
	 * 
	 * @see #compile(KnowledgeBase, TLModel, SearchExpression)
	 */
	public static QueryExecutor interpret(KnowledgeBase knowledgeBase, TLModel model, SearchExpression expr) {
		return executor(knowledgeBase, model, resolve(expr));
	}

	/**
	 * Binds the variables of the given expression.
	 * 
	 * @return The expression to evaluate.
	 */
	public static SearchExpression resolve(SearchExpression expr) {
		return DefResolver.resolve(expr);
	}

	/**
	 * Creates a {@link QueryExecutor}.
	 *
	 * @param expr
	 *        The search expression to execute.
	 * @return A new {@link QueryExecutor}.
	 */
	public static QueryExecutor executor(KnowledgeBase knowledgeBase, TLModel tlModel, SearchExpression expr) {
		return new DirectQueryExecutor(knowledgeBase, tlModel, expr);
	}

	/**
	 * Creates a default {@link EvalContext} without {@link DisplayContext} and output.
	 */
	public EvalContext context() {
		return context(null, null);
	}

	/**
	 * Creates a default rendering {@link EvalContext}.
	 */
	public EvalContext context(DisplayContext displayContext, TagWriter out) {
		return new EvalContext(getKnowledgeBase(), getTLModel(), displayContext, out);
	}

	/** The default {@link TLModel}. */
	private static TLModel model() {
		return ModelService.getApplicationModel();
	}

	/** The default {@link KnowledgeBase}. */
	private static KnowledgeBase kb() {
		return PersistencyLayer.getKnowledgeBase();
	}

	/**
	 * The {@link KnowledgeBase} for which the {@link #getSearch() search} was compiled.
	 * 
	 * @return Can be null, if the {@link SearchExpression} should not need a {@link KnowledgeBase}.
	 */
	protected abstract KnowledgeBase getKnowledgeBase();

	/** The {@link TLModel} for which the {@link #getSearch() search} was compiled. */
	protected abstract TLModel getTLModel();

	/**
	 * Disables the security check for the {@link #getSearch() compiled expression}.
	 *
	 * <p>
	 * By default, every executed expression applies security, i.e. elements that the current user
	 * is not allowed to discover are removed from the (intermediate) results, modifying operations
	 * require the corresponding write permission, and the {@link #executeWith(EvalContext, Args)
	 * result} of an execution is filtered for the current user's Discover right. Calling this method
	 * permanently switches security off for this {@link QueryExecutor}. It must therefore only be
	 * used for internal queries that must not be subject to the user's access rights.
	 * </p>
	 *
	 * <p>
	 * An expression with security is evaluated on behalf of the current user, an expression without
	 * security on behalf of the system, see {@link DiscoverRight#isComputedForUser()}.
	 * </p>
	 */
	public final void disableSecurity() {
		_securityEnabled = false;
		internalDisableSecurity();
	}

	/**
	 * Whether this executor applies the access rights of the current user.
	 *
	 * @see #disableSecurity()
	 */
	public final boolean isSecurityEnabled() {
		return _securityEnabled;
	}

	/**
	 * Implementation of {@link #disableSecurity()} switching the security check off in the
	 * {@link #getSearch() executed expression}.
	 */
	protected abstract void internalDisableSecurity();

	/**
	 * The {@link SearchExpression} being executed.
	 */
	public abstract SearchExpression getSearch();

	/**
	 * The type of the result of the executed expression.
	 *
	 * <p>
	 * It is the type of the expression as written, and does not depend on its
	 * {@link #getSearch() optimization}.
	 * </p>
	 *
	 * @return <code>null</code>, if the type is not known.
	 */
	public TLType getResultType() {
		return new TypeResolver(getTLModel()).resolve(getSearch());
	}

	/**
	 * Executes the expression with the given single argument.
	 * <p>
	 * Uses the {@link QueryExecutor#context() evaluation context}.
	 * </p>
	 * 
	 * @param arg
	 *        The single argument value to pass to the expression evaluation.
	 * @return The result of the expression evaluation.
	 * 
	 * @see #executeWith(DisplayContext, TagWriter, Args)
	 */
	public final Object execute(Object arg) {
		return executeWith(context(), Args.some(SearchExpression.normalizeValue(arg)));
	}

	/**
	 * Executes the expression with the given arguments.
	 * <p>
	 * Uses the {@link QueryExecutor#context() evaluation context}.
	 * </p>
	 * 
	 * @param args
	 *        The arguments to pass to the expression evaluation.
	 * @return The result of the expression.
	 */
	public final Object execute(Object... args) {
		return executeWith(context(), Args.some(args));
	}

	/**
	 * Executes the expression with the given arguments.
	 * <p>
	 * Uses the {@link QueryExecutor#context() evaluation context}.
	 * </p>
	 * 
	 * @param args
	 *        The arguments to pass to the expression evaluation.
	 * @return The result of the expression.
	 */
	public final Object executeWith(Args args) {
		return executeWith(context(), args);
	}

	/**
	 * Executes the expression without arguments, with a substitute for a read the user must not read.
	 *
	 * <p>
	 * Uses the {@link QueryExecutor#context() evaluation context}.
	 * </p>
	 *
	 * @param denied
	 *        The result where the evaluation reads a value the user must not read
	 *        ({@link ReadDenied}).
	 * @return The result of the expression, or the given substitute.
	 *
	 * @see ReadDenied#orElse(java.util.function.Supplier, Object)
	 */
	public final Object executeOr(Object denied) {
		return executeWithOr(Args.none(), denied);
	}

	/**
	 * Executes the expression with the given single argument, with a substitute for a read the user must not read.
	 *
	 * <p>
	 * Uses the {@link QueryExecutor#context() evaluation context}.
	 * </p>
	 *
	 * @param arg
	 *        The single argument to pass to the expression evaluation.
	 * @param denied
	 *        The result where the evaluation reads a value the user must not read
	 *        ({@link ReadDenied}).
	 * @return The result of the expression, or the given substitute.
	 *
	 * @see ReadDenied#orElse(java.util.function.Supplier, Object)
	 */
	public final Object executeOr(Object arg, Object denied) {
		return executeWithOr(Args.some(arg), denied);
	}

	/**
	 * Executes the expression with the given arguments, with a substitute for a read the user must not read.
	 *
	 * <p>
	 * Uses the {@link QueryExecutor#context() evaluation context}.
	 * </p>
	 *
	 * @param arg1
	 *        The first argument to pass to the expression evaluation.
	 * @param arg2
	 *        The second argument to pass to the expression evaluation.
	 * @param denied
	 *        The result where the evaluation reads a value the user must not read
	 *        ({@link ReadDenied}).
	 * @return The result of the expression, or the given substitute.
	 *
	 * @see ReadDenied#orElse(java.util.function.Supplier, Object)
	 */
	public final Object executeOr(Object arg1, Object arg2, Object denied) {
		return executeWithOr(Args.some(arg1, arg2), denied);
	}

	/**
	 * Executes the expression with the given arguments, with a substitute for a read the user must not read.
	 *
	 * <p>
	 * Uses the {@link QueryExecutor#context() evaluation context}.
	 * </p>
	 *
	 * @param arg1
	 *        The first argument to pass to the expression evaluation.
	 * @param arg2
	 *        The second argument to pass to the expression evaluation.
	 * @param arg3
	 *        The third argument to pass to the expression evaluation.
	 * @param denied
	 *        The result where the evaluation reads a value the user must not read
	 *        ({@link ReadDenied}).
	 * @return The result of the expression, or the given substitute.
	 *
	 * @see ReadDenied#orElse(java.util.function.Supplier, Object)
	 */
	public final Object executeOr(Object arg1, Object arg2, Object arg3, Object denied) {
		return executeWithOr(Args.some(arg1, arg2, arg3), denied);
	}

	/**
	 * Executes the expression with the given arguments, with a substitute for a read the user must not read.
	 *
	 * <p>
	 * Uses the {@link QueryExecutor#context() evaluation context}.
	 * </p>
	 *
	 * @param arg1
	 *        The first argument to pass to the expression evaluation.
	 * @param arg2
	 *        The second argument to pass to the expression evaluation.
	 * @param arg3
	 *        The third argument to pass to the expression evaluation.
	 * @param arg4
	 *        The fourth argument to pass to the expression evaluation.
	 * @param denied
	 *        The result where the evaluation reads a value the user must not read
	 *        ({@link ReadDenied}).
	 * @return The result of the expression, or the given substitute.
	 *
	 * @see ReadDenied#orElse(java.util.function.Supplier, Object)
	 */
	public final Object executeOr(Object arg1, Object arg2, Object arg3, Object arg4, Object denied) {
		return executeWithOr(Args.some(arg1, arg2, arg3, arg4), denied);
	}

	/**
	 * Executes the expression with the given arguments, with a substitute for a read the user must not read.
	 *
	 * <p>
	 * Uses the {@link QueryExecutor#context() evaluation context}.
	 * </p>
	 *
	 * @param args
	 *        The arguments to pass to the expression evaluation.
	 * @param denied
	 *        The result where the evaluation reads a value the user must not read
	 *        ({@link ReadDenied}).
	 * @return The result of the expression, or the given substitute.
	 *
	 * @see ReadDenied#orElse(java.util.function.Supplier, Object)
	 */
	public final Object executeWithOr(Args args, Object denied) {
		try {
			return executeWith(args);
		} catch (ReadDenied ex) {
			return denied;
		}
	}

	/**
	 * Executes the expression with the given arguments.
	 * 
	 * @param args
	 *        The arguments to pass to the expression evaluation.
	 * @return The result of the expression.
	 */
	public final Object executeWith(DisplayContext displayContext, TagWriter out, Args args) {
		return executeWith(context(displayContext, out), args);
	}

	/**
	 * Executes the expression with the given arguments.
	 *
	 * <p>
	 * Unless the security is {@link #disableSecurity() disabled}, the result is filtered for the
	 * current user's Discover right, see {@link SearchExpression#filterSecurity(Object)}. A
	 * {@link QueryExecutor} is the interface through which an application executes a
	 * <i>TL-Script</i>, therefore its result must not contain objects that the current user is not
	 * allowed to discover - the caller does not have to remember to secure it.
	 * </p>
	 *
	 * <p>
	 * The filter removes those objects without saying so. A caller that wants to report what was
	 * removed (for example as "N rows hidden by access rights") creates the context with
	 * {@link #context()}, attaches a {@link SecurityFilterReport} through
	 * {@link EvalContext#setSecurityReport(SecurityFilterReport)} and inspects the report after the
	 * execution. With the security {@link #disableSecurity() switched off}, nothing is filtered and
	 * therefore nothing is recorded.
	 * </p>
	 *
	 * <p>
	 * The arguments are passed on as they are: an object source filters what it delivers (R4 of the
	 * Discover specification), so the caller handing an object to a secured script is responsible
	 * for delivering only objects the current user may discover, like every other object source.
	 * </p>
	 *
	 * @param args
	 *        The arguments to pass to the expression evaluation.
	 * @return The result of the expression.
	 *
	 * @see #executeIntermediate(EvalContext, Args)
	 *      Execution from within an ongoing evaluation, whose result is an intermediate one.
	 */
	public final Object executeWith(EvalContext definitions, Args args) {
		Object result = evaluate(definitions, args);
		if (_securityEnabled) {
			return SearchExpression.filterSecurity(result, definitions.getSecurityReport());
		}
		return result;
	}

	/**
	 * Executes the expression with the given arguments <em>without</em> filtering the result for the
	 * current user's Discover right.
	 *
	 * <p>
	 * This is the execution of an expression whose result is an <em>intermediate</em> value of a
	 * larger operation and is not handed to the user: a configured function called from another
	 * script, or a step of a technical pipeline such as the XML importer resolving the object to link
	 * to. Such a result must not be filtered, since an object that the operation navigates through,
	 * links to, or only counts must not be dropped just because the user may not discover it. Securing
	 * the value that the operation finally delivers is the job of that operation - for a script, of
	 * the {@link #executeWith(EvalContext, Args) execution} that started it.
	 * </p>
	 *
	 * <p>
	 * The security of the executed expression itself (denying access to the attributes of an object
	 * the user must not read, requiring write permissions for modifications) is unaffected: it is
	 * part of the {@link #getSearch() expression} and applies here as well, unless it was
	 * {@link #disableSecurity() switched off}.
	 * </p>
	 *
	 * @param args
	 *        The arguments to pass to the expression evaluation.
	 * @return The unfiltered result of the expression.
	 */
	@FrameworkInternal
	public final Object executeIntermediate(EvalContext definitions, Args args) {
		return evaluate(definitions, args);
	}

	/**
	 * Executes the expression with the given arguments <em>without</em> filtering the result for the
	 * current user's Discover right.
	 * <p>
	 * Uses the {@link QueryExecutor#context() evaluation context}.
	 * </p>
	 *
	 * @param args
	 *        The arguments to pass to the expression evaluation.
	 * @return The unfiltered result of the expression.
	 *
	 * @see #executeIntermediate(EvalContext, Args)
	 */
	@FrameworkInternal
	public final Object executeIntermediate(Object... args) {
		return executeIntermediate(context(), Args.some(args));
	}

	/**
	 * Evaluates the {@link #getSearch() expression} on behalf of the current user if it applies
	 * security, and on behalf of the system if its security is {@link #disableSecurity() switched
	 * off}, see {@link DiscoverRight#computeForUser(boolean, java.util.function.Supplier)}.
	 *
	 * <p>
	 * So the string conversion of a value in the script follows the security of the script: a
	 * secured script gets the text that its user may see, an unsecured script gets the text as it is
	 * stored.
	 * </p>
	 *
	 * @see ScriptSecurity#evaluate(boolean, java.util.function.Supplier)
	 */
	private Object evaluate(EvalContext definitions, Args args) {
		return ScriptSecurity.evaluate(_securityEnabled, () -> internalExecuteWith(definitions, args));
	}

	/**
	 * Implementation of {@link #executeWith(EvalContext, Args)} evaluating the
	 * {@link #getSearch() expression}.
	 *
	 * @param args
	 *        The arguments to pass to the expression evaluation.
	 * @return The raw (unfiltered) result of the expression.
	 */
	protected abstract Object internalExecuteWith(EvalContext definitions, Args args);

}