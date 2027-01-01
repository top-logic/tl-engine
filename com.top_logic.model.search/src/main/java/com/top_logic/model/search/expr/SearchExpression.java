/*
 * SPDX-FileCopyrightText: 2013 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import java.lang.reflect.Array;
import java.text.ParseException;
import java.util.AbstractList;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Map.Entry;
import java.util.RandomAccess;
import java.util.Set;
import java.util.TimeZone;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;

import com.top_logic.basic.ExceptionUtil;
import com.top_logic.basic.Logger;
import com.top_logic.basic.config.XmlDateTimeFormat;
import com.top_logic.basic.exception.I18NRuntimeException;
import com.top_logic.basic.io.binary.BinaryDataSource;
import com.top_logic.basic.shared.collection.CollectionUtilShared;
import com.top_logic.basic.thread.DryRun;
import com.top_logic.basic.thread.DryRun.SkippedCall;
import com.top_logic.basic.thread.StackTrace;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.time.TimeZones;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.Flavor;
import com.top_logic.layout.ScriptValues;
import com.top_logic.layout.basic.ThemeImage;
import com.top_logic.layout.provider.MetaResourceProvider;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.TLType;
import com.top_logic.model.search.WithSecurityCheck;
import com.top_logic.model.search.expr.interpreter.SearchExpressionPart;
import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.visit.ToString;
import com.top_logic.model.security.DiscoverRight;
import com.top_logic.util.TLContext;
import com.top_logic.util.error.TopLogicException;

/**
 * Node of the executable tree of a script.
 * 
 * <p>
 * A node is immutable. A processing that changes a tree creates nodes for the changed places and for
 * all nodes around them, and keeps all other nodes, see {@link #mapParts(UnaryOperator)}. Trees can
 * therefore share nodes, and a tree can be executed by several threads.
 * </p>
 * 
 * <p>
 * A node is a record, or an immutable class, if its contents must not decide about its equality. A
 * processing of a tree decides with a <code>switch</code> over the type of the node.
 * </p>
 * 
 * @implSpec An implementation overrides {@link Object#toString()} with {@link ToString#toString(SearchExpression)}, so
 *           that an error message shows the script.
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public interface SearchExpression extends SearchExpressionPart {

	/**
	 * Evaluates this expression.
	 * 
	 * @param context
	 *        The context information for the search.
	 * @return The evaluation result.
	 */
	default Object eval(EvalContext context) {
		return evalWith(context, Args.none());
	}

	/**
	 * Evaluates this expression.
	 * 
	 * @param context
	 *        The context information for the search.
	 * @param arg
	 *        The single function argument.
	 * @return The evaluation result.
	 */
	default Object eval(EvalContext context, Object arg) {
		return evalWith(context, Args.some(arg));
	}

	/**
	 * Evaluates this expression.
	 * 
	 * @param context
	 *        The context information for the search.
	 * @param args
	 *        Function arguments.
	 * @return The evaluation result.
	 */
	default Object eval(EvalContext context, Object... args) {
		return evalWith(context, Args.some(args));
	}

	/**
	 * Evaluates this expression.
	 * 
	 * @param context
	 *        The context information for the search.
	 * @param args
	 *        Function arguments.
	 * 
	 * @return The evaluation result.
	 */
	default Object evalWith(EvalContext context, Args args) {
		if (context == null) {
			// A constant applied as function while constants are folded at compile time, see
			// FunctionCall.evalAtCompileTime(Object[]): there is no scope to check.
			return internalCheckValue(internalEval(context, args));
		}
		context.enterNested();
		try {
			Object result = internalCheckValue(internalEval(context, args));
			if (!(this instanceof Var)) {
				// Reading a variable produces nothing new; its value was counted when it was built.
				context.checkResult(result);
			}
			return result;
		} catch (ScriptAbort ex) {
			throw ex;
		} catch (ReadDenied ex) {
			// A signal for the catch points of the script, not an evaluation failure.
			throw ex;
		} catch (I18NRuntimeException ex) {
			throw ex;
		} catch (Error | Exception ex) {
			if (context.isCancelled()) {
				// The cancellation, or a failure it caused: not an evaluation failure.
				throw ex;
			}
			DryRun dryRun = DryRun.current();
			if (dryRun != null && ex instanceof Exception) {
				Set<String> skipped = dryRun.getSkippedCalls().stream()
					.map(SkippedCall::operation).collect(Collectors.toCollection(LinkedHashSet::new));
				if (!skipped.isEmpty()) {
					// The most likely reason is the missing result of a function that was not executed.
					throw new TopLogicException(
						I18NConstants.ERROR_EVALUATION_FAILED_IN_DRY_RUN__EXPR_FUNCTIONS.fill(this,
							String.join(", ", skipped)),
						ex);
				}
			}
			// The variables are rendered immediately: the context is modified by further
			// evaluation, e.g. when the catch function of try() binds this message to a variable.
			throw new TopLogicException(
				I18NConstants.ERROR_EVALUATION_FAILED__EXPR_ARGS_DEFS.fill(this, args, context.toString()), ex);
		} finally {
			context.leaveNested();
		}
	}

	/**
	 * Applies this function to the given arguments, where only the decision is used, whether its result is
	 * {@link #isTrue(Object) equivalent to true}.
	 *
	 * @see #evalWith(EvalContext, Args)
	 * @see #evalCondition(SearchExpression, EvalContext, Args)
	 */
	default boolean testWith(EvalContext context, Args args) {
		return isTrue(evalWith(context, args));
	}

	/**
	 * Checks the given value to adhere to TL-Script number semantics.
	 */
	static Object internalCheckValue(Object result) {
		if (result instanceof Integer || result instanceof Long || result instanceof Short || result instanceof Byte) {
			Logger.error(
				"Numbers in TL-Script must be represented as Double only. Use SearchExpression.toNumber() before returning a number from a TL-Script function.",
				new StackTrace());
			return toNumber(((Number) result).longValue());
		}
		if (result instanceof Float) {
			Logger.error(
				"Numbers in TL-Script must be represented as Double only. Use SearchExpression.toNumber() before returning a number from a TL-Script function.",
				new StackTrace());
			return toNumber(((Number) result).floatValue());
		}
		return result;
	}

	/**
	 * Normalizes a (numeric) value to TL-Script semantics.
	 */
	static Object normalizeValue(Object result) {
		if (result instanceof Integer || result instanceof Long || result instanceof Short || result instanceof Byte) {
			return toNumber(((Number) result).longValue());
		}
		if (result instanceof Float) {
			return toNumber(((Number) result).floatValue());
		}
		if (result == null) {
			return null;
		}
		if (result.getClass().isArray()) {
			return new AbstractList<>() {
				@Override
				public int size() {
					return Array.getLength(result);
				}

				@Override
				public Object get(int index) {
					return Array.get(result, index);
				}
			};
		}
		return result;
	}

	/**
	 * Implementation of {@link #evalWith(EvalContext, Args)}
	 */
	Object internalEval(EvalContext definitions, Args args);

	/**
	 * Applies the given mapping to each direct part of this node.
	 * 
	 * <p>
	 * The parts are mapped in the order of the components of the node. A missing optional part is not
	 * mapped.
	 * </p>
	 * 
	 * @param mapping
	 *        Computes the replacement of a part, or returns the part itself, if it stays.
	 * @return This node, if the mapping returned each part itself. Otherwise a node of the same kind with
	 *         the mapped parts. Whether a part has changed, is decided by object identity.
	 */
	SearchExpression mapParts(UnaryOperator<SearchExpression> mapping);

	/**
	 * The direct parts of this node in the order of {@link #mapParts(UnaryOperator)}.
	 */
	default List<SearchExpression> parts() {
		List<SearchExpression> result = new ArrayList<>();
		mapParts(part -> {
			result.add(part);
			return part;
		});
		return result;
	}

	/**
	 * Implementation of {@link #mapParts(UnaryOperator)} for a list of parts.
	 * 
	 * @param parts
	 *        The parts, <code>null</code> for a missing optional part.
	 * @return The given list, if the mapping returned each part itself.
	 */
	static List<SearchExpression> mapAll(List<SearchExpression> parts, UnaryOperator<SearchExpression> mapping) {
		List<SearchExpression> result = new ArrayList<>(parts.size());
		boolean changed = false;
		for (SearchExpression part : parts) {
			SearchExpression mapped = part == null ? null : mapping.apply(part);
			changed |= mapped != part;
			result.add(mapped);
		}
		return changed ? result : parts;
	}

	/**
	 * Converts the given value to a {@link List}.
	 */
	static List<?> asList(Object value) {
		if (value instanceof List<?>) {
			return (List<?>) value;
		} else if (value instanceof Collection<?>) {
			return new ArrayList<>((Collection<?>) value);
		} else if (value instanceof Object[]) {
			return Arrays.asList((Object[]) value);
		} else {
			return CollectionUtilShared.singletonOrEmptyList(value);
		}
	}

	/**
	 * Converts the given value to a {@link Set}.
	 */
	static Set<?> asSet(Object value) {
		if (value instanceof Set<?> set) {
			return set;
		} else if (value instanceof Collection<?> coll) {
			return new LinkedHashSet<>(coll);
		} else if (value == null) {
			return Collections.emptySet();
		} else {
			return Collections.singleton(value);
		}
	}

	/**
	 * Cast to {@link Collection} ensuring a non-<code>null</code> result.
	 * <p>
	 * If the value is not null and not a {@link Collection}, it is put into one. This is a
	 * workaround for search expressions that should return a collection but instead return a single
	 * value. This can happen in navigations, for example. Solving them the right way is not worth
	 * the effort, currently.
	 * </p>
	 */
	static Collection<?> asCollection(Object value) {
		if (value instanceof Collection<?>) {
			return (Collection<?>) value;
		} else if (value instanceof Map<?, ?>) {
			return ((Map<?, ?>) value).entrySet();
		} else if (value == null) {
			return Collections.emptyList();
		} else if (value.getClass().isArray()) {
			return Arrays.asList((Object[]) value);
		} else {
			return Collections.singletonList(value);
		}
	}

	/**
	 * Creates a {@link Predicate} that accepts only {@link TLObject} that the current user is
	 * allowed to discover, see {@link DiscoverRight#isDiscoverable(Person, Object)}.
	 */
	static Predicate<TLObject> securityFilter() {
		Person user = TLContext.currentUser();
		return input -> DiscoverRight.isDiscoverable(user, input);
	}

	/**
	 * Restricts a value delivered by an object source to the objects the current user may discover.
	 *
	 * @param value
	 *        The value delivered by the source.
	 * @param usesSecurity
	 *        Whether the delivering expression is evaluated with security, see
	 *        {@link WithSecurityCheck#usesSecurity()}.
	 * @return The value without undiscoverable objects (see {@link #filterSecurity(Object)}), or
	 *         the given value if security is not used.
	 */
	static Object discoverable(Object value, boolean usesSecurity) {
		return usesSecurity ? filterSecurity(value) : value;
	}

	/**
	 * Filters the given value such that the result contains only elements that the current user is
	 * allowed to discover (removes the business objects the user must not discover).
	 *
	 * @see #filterSecurity(Person, Object)
	 */
	static Object filterSecurity(Object value) {
		return filterSecurity(TLContext.currentUser(), value, null);
	}

	/**
	 * Filters the given value such that the result contains only elements that the current user is
	 * allowed to discover, recording the removed objects in the given report.
	 *
	 * @param value
	 *        The value to filter for security. May be null.
	 * @param report
	 *        The report collecting the removed objects. May be <code>null</code>, then nothing is
	 *        recorded.
	 *
	 * @see #filterSecurity(Person, Object, SecurityFilterReport)
	 */
	static Object filterSecurity(Object value, SecurityFilterReport report) {
		return filterSecurity(TLContext.currentUser(), value, report);
	}

	/**
	 * Filters the given value such that the result contains only elements that the given user is
	 * allowed to discover.
	 *
	 * <p>
	 * Which values are filtered and which are kept is described at
	 * {@link DiscoverRight#filter(Person, Object, java.util.function.Consumer)}.
	 * </p>
	 *
	 * @param value
	 *        The value to filter for security. May be null;
	 *
	 * @return A value containing only allowed elements. When the value is (recursively) allowed,
	 *         the given value is returned.
	 */
	static Object filterSecurity(Person user, Object value) {
		return filterSecurity(user, value, null);
	}

	/**
	 * Filters the given value such that the result contains only elements that the given user is
	 * allowed to discover, recording the removed objects in the given report.
	 *
	 * <p>
	 * Which values are filtered and which are kept is described at
	 * {@link DiscoverRight#filter(Person, Object, java.util.function.Consumer)}.
	 * </p>
	 *
	 * @param user
	 *        The user whose discover right decides.
	 * @param value
	 *        The value to filter for security. May be null.
	 * @param report
	 *        The report collecting the removed objects. May be <code>null</code>, then nothing is
	 *        recorded.
	 *
	 * @return A value containing only allowed elements. When the value is (recursively) allowed,
	 *         the given value is returned.
	 */
	static Object filterSecurity(Person user, Object value, SecurityFilterReport report) {
		return DiscoverRight.filter(user, value, report == null ? null : report::dropped);
	}

	/**
	 * Unwraps a given single element collection.
	 * 
	 * @param value
	 *        The potential single-element collection.
	 */
	default Object asSingleElement(Object value) {
		return asSingleElement(this, value);
	}

	/**
	 * Unwraps a given single element collection.
	 * 
	 * @param context
	 *        The {@link SearchExpressionPart} context in which the evaluation occurs (for error
	 *        reporting).
	 * @param value
	 *        The potential single-element collection.
	 */
	static Object asSingleElement(SearchExpressionPart context, Object value) {
		if (value instanceof Collection<?>) {
			Collection<?> collection = (Collection<?>) value;
			int size = collection.size();
			switch (size) {
				case 0:
					return null;
				case 1:
					return firstElement(collection);
				default:
					throw new TopLogicException(
						I18NConstants.ERROR_MORE_THAN_A_SINGLE_ELEMENT__VAL_EXPR.fill(value, context));
			}
		} else {
			return value;
		}
	}

	private static <T> T firstElement(Collection<T> collection) {
		if (collection instanceof RandomAccess) {
			return ((List<T>) collection).get(0);
		} else {
			return collection.iterator().next();
		}
	}

	/**
	 * Converts the given object to an {@link TLObject}.
	 * 
	 * <p>
	 * If the value is an {@link KnowledgeItem} its {@link KnowledgeItem#getWrapper()} is returned.
	 * </p>
	 * 
	 * @param value
	 *        Must be <code>null</code>, a {@link TLObject}, or convertible to an {@link TLObject}.
	 */
	default TLObject asTLObject(Object value) {
		return asTLObject(this, value);
	}

	/**
	 * Converts the given object to an {@link TLObject} and ensures the value is not
	 * <code>null</code>.
	 * 
	 * <p>
	 * If the value is an {@link KnowledgeItem} its {@link KnowledgeItem#getWrapper()} is returned.
	 * </p>
	 * 
	 * @param value
	 *        Must be <code>null</code>, a {@link TLObject}, or convertible to an {@link TLObject}.
	 */
	default TLObject asTLObjectNonNull(Object value) {
		return asTLObjectNonNull(this, value);
	}

	/**
	 * Converts the given object to an {@link TLObject} and ensures the value is not
	 * <code>null</code>.
	 * 
	 * <p>
	 * If the value is an {@link KnowledgeItem} its {@link KnowledgeItem#getWrapper()} is returned.
	 * </p>
	 * 
	 * @param context
	 *        The {@link SearchExpressionPart} context in which the evaluation occurs (for error
	 *        reporting).
	 * @param value
	 *        Must be <code>null</code>, a {@link TLObject}, or convertible to an {@link TLObject}.
	 * 
	 * @see #asTLObject(SearchExpressionPart, Object)
	 */
	static TLObject asTLObjectNonNull(SearchExpressionPart context, Object value) {
		return notNull(context, asTLObject(context, value));
	}

	/**
	 * Dynamic cast to {@link TLStructuredTypePart} with user-readable error message.
	 *
	 * @param expr
	 *        The evaluated expression.
	 * @param value
	 *        The evaluation value.
	 * @return The given value cast to {@link TLStructuredTypePart}.
	 */
	static TLStructuredTypePart asTypePart(SearchExpressionPart expr, Object value) {
		if (!(value instanceof TLStructuredTypePart)) {
			throw new TopLogicException(
				I18NConstants.ERROR_NOT_A_TYPE_PART__EXPR_VALUE.fill(expr, value));
		}
		return (TLStructuredTypePart) value;
	}

	/**
	 * Dynamic cast to {@link TLReference} with user-readable error message.
	 *
	 * @param expr
	 *        The evaluated expression.
	 * @param value
	 *        The evaluation value.
	 * @return The given value cast to {@link TLReference}.
	 */
	static TLReference asReference(SearchExpressionPart expr, Object value) {
		if (!(value instanceof TLReference)) {
			throw new TopLogicException(
				I18NConstants.ERROR_NOT_A_REFERENCE__EXPR_VALUE.fill(expr, value));
		}
		return (TLReference) value;
	}

	/**
	 * Dynamic cast to {@link TLType} with user-readable error message and ensures the value is not
	 * <code>null</code>.
	 *
	 * @param value
	 *        The evaluation value.
	 * @return The given value cast to {@link TLType}.
	 */
	default TLType asTypeNonNull(Object value) {
		return asTypeNonNull(this, value);
	}

	/**
	 * Dynamic cast to {@link TLType} with user-readable error message.
	 *
	 * @param value
	 *        The evaluation value. Must be <code>null</code> or a {@link TLType}.
	 * @return The given value cast to {@link TLType}.
	 */
	default TLType asType(Object value) {
		return asType(this, value);
	}

	/**
	 * Dynamic cast to {@link TLType} with user-readable error message and ensures the value is not
	 * <code>null</code>.
	 *
	 * @param context
	 *        The {@link SearchExpression} context in which the evaluation occurs (for error
	 *        reporting).
	 * @param value
	 *        The evaluation value.
	 * @return The given value cast to {@link TLType}.
	 */
	static TLType asTypeNonNull(SearchExpressionPart context, Object value) {
		return asType(context, notNull(context, value));
	}

	/**
	 * Dynamic cast to {@link TLType} with user-readable error message.
	 *
	 * @param context
	 *        The {@link SearchExpression} context in which the evaluation occurs (for error
	 *        reporting).
	 * @param value
	 *        The evaluation value. Must be <code>null</code> or a {@link TLType}.
	 * @return The given value cast to {@link TLType}.
	 */
	static TLType asType(SearchExpressionPart context, Object value) {
		if (value == null) {
			return null;
		}
		if (value instanceof TLType) {
			return (TLType) value;
		}
		throw new TopLogicException(I18NConstants.ERROR_NOT_A_TYPE__VAL_EXPR.fill(value, context));
	}

	/**
	 * Dynamic cast to {@link TLStructuredType} with user-readable error message and ensures the
	 * value is not <code>null</code>.
	 *
	 * @param value
	 *        The evaluation value.
	 * @param expr
	 *        The evaluated expression.
	 * @return The given value cast to {@link TLStructuredType}.
	 */
	static TLStructuredType asStructuredTypeNonNull(Object value, SearchExpressionPart expr) {
		return asStructuredType(notNull(expr, value), expr);
	}

	/**
	 * Dynamic cast to {@link TLStructuredType} with user-readable error message.
	 *
	 * @param value
	 *        The evaluation value. Must be <code>null</code> or a {@link TLStructuredType}.
	 * @param expr
	 *        The evaluated expression.
	 * @return The given value cast to {@link TLStructuredType}.
	 */
	static TLStructuredType asStructuredType(Object value, SearchExpressionPart expr) {
		if (value == null) {
			return null;
		}
		if (value instanceof TLStructuredType) {
			return (TLStructuredType) value;
		}
		throw new TopLogicException(I18NConstants.ERROR_NOT_A_TYPE__VAL_EXPR.fill(value, expr));
	}

	/** 
	 * Ensures that the given value is non-null.
	 */
	static <T> T notNull(SearchExpressionPart context, T result) {
		if (result == null) {
			throw new TopLogicException(I18NConstants.ERROR_UNEXPECTED_NULL_VALUE__EXPR.fill(context));
		}
		return result;
	}

	/**
	 * Converts the given object to an {@link TLObject} of a concrete sub-type not allowing
	 * <code>null</code>.
	 * 
	 * <p>
	 * If the value is an {@link KnowledgeItem} its {@link KnowledgeItem#getWrapper()} is returned.
	 * </p>
	 * 
	 * @param expectedType
	 *        The expected type.
	 * @param context
	 *        The {@link SearchExpressionPart} context in which the evaluation occurs (for error
	 *        reporting).
	 * @param value
	 *        Must be <code>null</code>, a {@link TLObject}, or convertible to an {@link TLObject}.
	 */
	static <T extends TLObject> T asTLObjectNotNull(Class<T> expectedType, SearchExpressionPart context,
			Object value) {
		return notNull(context, asTLObject(expectedType, context, value));
	}

	/**
	 * Converts the given object to an {@link TLObject} of a concrete sub-type.
	 * 
	 * <p>
	 * If the value is an {@link KnowledgeItem} its {@link KnowledgeItem#getWrapper()} is returned.
	 * </p>
	 * 
	 * @param expectedType
	 *        The expected type.
	 * @param context
	 *        The {@link SearchExpressionPart} context in which the evaluation occurs (for error
	 *        reporting).
	 * @param value
	 *        Must be <code>null</code>, a {@link TLObject}, or convertible to an {@link TLObject}.
	 */
	static <T extends TLObject> T asTLObject(Class<T> expectedType, SearchExpressionPart context, Object value) {
		TLObject result = asTLObject(context, value);
		if (result == null) {
			return null;
		}

		if (!expectedType.isInstance(result)) {
			throw new TopLogicException(I18NConstants.ERROR_UNEXPECTED_TYPE__EXPECTED_VAL_EXPR.fill(expectedType,
				value, context));
		}

		return expectedType.cast(result);
	}

	/**
	 * Converts the given object to an {@link TLObject}.
	 * 
	 * <p>
	 * If the value is an {@link KnowledgeItem} its {@link KnowledgeItem#getWrapper()} is returned.
	 * </p>
	 * 
	 * @param context
	 *        The {@link SearchExpressionPart} context in which the evaluation occurs (for error
	 *        reporting).
	 * @param value
	 *        Must be <code>null</code>, a {@link TLObject}, or convertible to an {@link TLObject}.
	 */
	static TLObject asTLObject(SearchExpressionPart context, Object value) {
		Object singleton = asSingleElement(context, value);

		TLObject self;
		if (singleton instanceof TLObject) {
			self = (TLObject) singleton;
		} else if (singleton instanceof KnowledgeItem) {
			self = ((KnowledgeItem) singleton).getWrapper();
		} else if (singleton == null) {
			self = null;
		} else {
			throw new TopLogicException(I18NConstants.ERROR_NOT_A_TL_OBJECT__VAL_EXPR.fill(value, context));
		}
		return self;
	}

	/**
	 * Converts the given value to a function that can be applied to arguments.
	 * 
	 * <p>
	 * A value that is no function is interpreted as constant function returning this value for all
	 * arguments, in the same way as {@link Call} does. This includes <code>null</code>: A caller
	 * with an optional function argument must check for <code>null</code> before.
	 * </p>
	 * 
	 * @param value
	 *        The result of evaluating a function expression.
	 * @return The function to apply using {@link #evalWith(EvalContext, Args)}.
	 * 
	 * @see #evalFunction(EvalContext)
	 */
	static SearchExpression asSearchExpression(Object value) {
		if (value instanceof SearchExpression function) {
			return function;
		}
		return SearchExpressionFactory.literal(value);
	}

	/**
	 * Evaluates this expression to a function that can be applied to arguments.
	 * 
	 * <p>
	 * An expression that receives a function as operand must not pass the arguments directly to the
	 * operand using {@link #evalWith(EvalContext, Args)}: Only a {@link Lambda} written in place
	 * consumes them. Any other expression, e.g. a {@link Var} access, ignores the arguments and
	 * delivers the function itself. Therefore, the operand is evaluated once with this method and
	 * the result is applied to the arguments, potentially multiple times.
	 * </p>
	 * 
	 * <p>
	 * A {@link Lambda} written in place is its own result and is applied in the given context. This
	 * avoids copying the context for each application, and keeps the {@link EvalContext#getOut()
	 * output} accessible to the function. A function value captured by evaluating a {@link Lambda}
	 * has no access to the output.
	 * </p>
	 * 
	 * @param definitions
	 *        The context to evaluate this expression in. The resulting function must be applied in the
	 *        same context.
	 * @return The function to apply using {@link #evalWith(EvalContext, Args)}. A value that is no
	 *         function is converted using {@link #asSearchExpression(Object)}.
	 */
	default SearchExpression evalFunction(EvalContext definitions) {
		return asSearchExpression(eval(definitions));
	}

	/**
	 * Converts the given value to a {@link Map}.
	 */
	default Map<?, ?> asMap(Object value) {
		return asMap(this, value);
	}

	/**
	 * Converts the given value to a {@link Map}.
	 *
	 * @param context
	 *        The {@link SearchExpressionPart} context in which the evaluation occurs (for error
	 *        reporting).
	 */
	static Map<?, ?> asMap(SearchExpressionPart context, Object value) {
		if (!(value instanceof Map<?, ?>)) {
			throw new TopLogicException(I18NConstants.ERROR_NOT_A_STRUCT__VAL_EXPR.fill(value, context));
		}
		return (Map<?, ?>) value;
	}

	/**
	 * Converts the given value to a {@link Entry}.
	 */
	default Entry<?, ?> asEntry(Object value) {
		return asEntry(this, value);
	}

	/**
	 * Converts the given value to a {@link Entry}.
	 *
	 * @param context
	 *        The {@link SearchExpressionPart} context in which the evaluation occurs (for error
	 *        reporting).
	 */
	static Entry<?, ?> asEntry(SearchExpressionPart context, Object value) {
		if (!(value instanceof Entry<?, ?>)) {
			throw new TopLogicException(I18NConstants.ERROR_NOT_A_STRUCT_ENTRY__VAL_EXPR.fill(value, context));
		}
		return (Entry<?, ?>) value;
	}

	/**
	 * Converts the given value to an <code>long</code> value.
	 */
	static long asLong(SearchExpressionPart context, Object value) {
		return asLong(context, value, 0L);
	}

	/**
	 * Converts the given value to an <code>long</code> value with a given default value for
	 * <code>null</code>.
	 */
	static long asLong(SearchExpressionPart context, Object value, long defaultValue) {
		value = asSingleElement(context, value);
		if (value == null) {
			return defaultValue;
		} else if (value instanceof Number) {
			return ((Number) value).longValue();
		} else if (value instanceof String) {
			try {
				return Long.parseLong((String) value);
			} catch (NumberFormatException ex) {
				throw new TopLogicException(I18NConstants.ERROR_NUMBER_REQUIRED__VALUE_EXPR.fill(value, context), ex);
			}
		} else {
			throw new TopLogicException(I18NConstants.ERROR_NUMBER_REQUIRED__VALUE_EXPR.fill(value, context));
		}
	}

	/**
	 * Converts the given value to an <code>long</code> value.
	 */
	default long asLong(Object value) {
		return asLong(this, value);
	}

	/**
	 * Converts the given value to an <code>long</code> value with a given default value for
	 * <code>null</code>.
	 */
	default long asLong(Object value, long defaultValue) {
		return asLong(this, value, defaultValue);
	}

	/**
	 * Converts the given value to an <code>int</code> value.
	 */
	static int asInt(SearchExpressionPart context, Object value) {
		return asInt(context, value, 0);
	}

	/**
	 * Converts the given value to an <code>int</code> value.
	 */
	static int asInt(SearchExpressionPart context, Object value, int defaultValue) {
		value = asSingleElement(context, value);
		if (value == null) {
			return defaultValue;
		} else if (value instanceof Number) {
			return ((Number) value).intValue();
		} else if (value instanceof String) {
			try {
				return Integer.parseInt((String) value);
			} catch (NumberFormatException ex) {
				throw new TopLogicException(I18NConstants.ERROR_NUMBER_REQUIRED__VALUE_EXPR.fill(value, context), ex);
			}
		} else {
			throw new TopLogicException(I18NConstants.ERROR_NUMBER_REQUIRED__VALUE_EXPR.fill(value, context));
		}
	}

	/**
	 * Converts the given value to an <code>int</code> value.
	 */
	default int asInt(Object value) {
		return asInt(this, value, 0);
	}

	/**
	 * Converts the given value to an <code>int</code> value.
	 */
	default int asInt(Object value, int defaultValue) {
		return asInt(this, value, defaultValue);
	}

	/**
	 * Converts the given value to an <code>double</code> value.
	 */
	static double asDouble(SearchExpressionPart context, Object value) {
		return asDouble(context, value, 0.0);
	}

	/**
	 * Converts the given value to an <code>double</code> value.
	 */
	static double asDouble(SearchExpressionPart context, Object value, double defaultValue) {
		value = asSingleElement(context, value);
		if (value == null) {
			return defaultValue;
		} else if (value instanceof Number) {
			return ((Number) value).doubleValue();
		} else if (value instanceof String) {
			try {
				return Double.parseDouble((String) value);
			} catch (NumberFormatException ex) {
				throw new TopLogicException(I18NConstants.ERROR_NUMBER_REQUIRED__VALUE_EXPR.fill(value, context), ex);
			}
		} else {
			throw new TopLogicException(I18NConstants.ERROR_NUMBER_REQUIRED__VALUE_EXPR.fill(value, context));
		}
	}

	/**
	 * Converts the given number to an object according to TL-Script number semantics.
	 */
	static Double toNumber(float value) {
		return Double.valueOf(value);
	}

	/**
	 * Converts the given number to an object according to TL-Script number semantics.
	 * 
	 * <p>
	 * Note: Use this method before returning a potentially numeric value from a TL-Script function.
	 * </p>
	 */
	static Double toNumber(double value) {
		return Double.valueOf(value);
	}

	/**
	 * Converts the given number to an object according to TL-Script number semantics.
	 * 
	 * <p>
	 * Note: Use this method before returning a numeric value from a TL-Script function.
	 * </p>
	 */
	static Double toNumber(int value) {
		return SmallNumbers.toDouble(value);
	}

	/**
	 * Converts the given number to an object according to TL-Script number semantics.
	 * 
	 * <p>
	 * Note: Use this method before returning a numeric value from a TL-Script function.
	 * </p>
	 */
	static Double toNumber(long value) {
		return SmallNumbers.toDouble(value);
	}

	/**
	 * Converts the given value to an <code>double</code> value.
	 */
	default double asDouble(Object value) {
		return asDouble(this, value, 0.0);
	}

	/**
	 * Converts the given value to an <code>double</code> value.
	 */
	default double asDouble(Object value, double defaultValue) {
		return asDouble(this, value, defaultValue);
	}

	/**
	 * Converts the given value to a <code>float</code> value.
	 */
	static float asFloat(SearchExpressionPart context, Object value) {
		return asFloat(context, value, 0.0f);
	}

	/**
	 * Converts the given value to a <code>float</code> value with a given default value for
	 * <code>null</code>.
	 */
	static float asFloat(SearchExpressionPart context, Object value, float defaultValue) {
		value = asSingleElement(context, value);
		if (value == null) {
			return defaultValue;
		} else if (value instanceof Number) {
			return ((Number) value).floatValue();
		} else if (value instanceof String) {
			try {
				return Float.parseFloat((String) value);
			} catch (NumberFormatException ex) {
				throw new TopLogicException(I18NConstants.ERROR_NUMBER_REQUIRED__VALUE_EXPR.fill(value, context), ex);
			}
		} else {
			throw new TopLogicException(I18NConstants.ERROR_NUMBER_REQUIRED__VALUE_EXPR.fill(value, context));
		}
	}

	/**
	 * Converts the given value to a <code>float</code> value.
	 */
	default float asFloat(Object value) {
		return asFloat(this, value, 0.0f);
	}

	/**
	 * Converts the given value to a <code>float</code> value with a given default value for
	 * <code>null</code>.
	 */
	default float asFloat(Object value, float defaultValue) {
		return asFloat(this, value, defaultValue);
	}

	/**
	 * Converts the given value to an <code>Boolean</code> value in the most fuzzy sense.
	 */
	static Boolean asBoolean(Object value) {
		return Boolean.valueOf(isTrue(value));
	}

	/**
	 * Evaluates an expression whose value is only used to decide, whether it is {@link #isTrue(Object)
	 * equivalent to true}.
	 *
	 * <p>
	 * The database decides, whether a query has a result, if this is possible without checking each hit.
	 * </p>
	 *
	 * @param args
	 *        The arguments for the evaluation of the condition.
	 */
	static boolean evalCondition(SearchExpression condition, EvalContext definitions, Args args) {
		return ResultCount.isTrue(condition, definitions, args);
	}

	/**
	 * Whether the given value is considered to be equivalent to <code>true</code> in a boolean
	 * context.
	 */
	static boolean isTrue(Object value) {
		if (value == null) {
			return false;
		}
		if (value instanceof Boolean) {
			return ((Boolean) value).booleanValue();
		}
		if (value instanceof Collection<?>) {
			return !((Collection<?>) value).isEmpty();
		}
		if (value instanceof CharSequence) {
			return ((CharSequence) value).length() > 0;
		}
		return true;
	}

	/**
	 * Converts the given value to a {@link String} value.
	 */
	static String asString(Object value) {
		return asString(value, "");
	}

	/**
	 * Converts the given value to a {@link String} value with a given default value to use for
	 * <code>null</code>.
	 */
	static String asString(Object value, String defaultValue) {
		return ScriptValues.asString(value, defaultValue);
	}
	
	/**
	 * Converts the given value to a {@link Date}.
	 * 
	 * <p>
	 * Supported argument types are {@link Date}, {@link Calendar}, {@link Number}.
	 * </p>
	 */
	default Date asDate(Object self) {
		return asDate(this, self);
	}

	/**
	 * Converts the given value to a {@link Date}.
	 * 
	 * <p>
	 * Supported argument types are {@link Date}, {@link Calendar}, {@link Number}.
	 * </p>
	 *
	 * @param context
	 *        The {@link SearchExpressionPart} context in which the evaluation occurs (for error
	 *        reporting).
	 */
	static Date asDate(SearchExpressionPart context, Object self) {
		if (self instanceof Date) {
			return (Date) self;
		} else if (self instanceof Calendar) {
			return ((Calendar) self).getTime();
		} else if (self instanceof Number) {
			return new Date(((Number) self).longValue());
		} else if (self instanceof CharSequence) {
			try {
				return (Date) XmlDateTimeFormat.INSTANCE.parseObject(self.toString());
			} catch (ParseException ex) {
				throw new TopLogicException(
					I18NConstants.ERROR_INVALID_DATE_FORMAT__VAL_EXPR_MSG
						.fill(self, context, ExceptionUtil.reasonKey(ex)));
			}
		} else {
			throw new TopLogicException(I18NConstants.ERROR_NOT_A_DATE__VAL_EXPR.fill(self, context));
		}
	}

	/**
	 * Converts the given value to a {@link Calendar} or reports an error, if this is not possible.
	 */
	default Calendar asCalendar(Object self) {
		return asCalendar(this, self);
	}

	/**
	 * Converts the given value to a {@link Calendar} or reports an error, if this is not possible.
	 *
	 * @param context
	 *        The {@link SearchExpressionPart} context in which the evaluation occurs (for error
	 *        reporting).
	 */
	static Calendar asCalendar(SearchExpressionPart context, Object self) {
		if (self instanceof Calendar) {
			return (Calendar) self;
		}

		throw new TopLogicException(I18NConstants.ERROR_NOT_A_CALENDAR__VAL_EXPR.fill(self, context));
	}

	/**
	 * Converts the given value to a {@link TimeZone} or reports an error, if this is not possible.
	 *
	 * <p>
	 * The value may be a {@link TimeZone} instance, a {@link Calendar} (whose
	 * {@link Calendar#getTimeZone()} is used), or a zone-id {@link String}. Two zone-ids are treated
	 * specially: {@value #SYSTEM_TIME_ZONE} resolves to the application's
	 * {@link TimeZones#systemTimeZone()}, and {@value #USER_TIME_ZONE} resolves to the current user's
	 * {@link ThreadContext#getTimeZone()}.
	 * </p>
	 */
	default TimeZone asTimeZone(Object self) {
		return asTimeZone(this, self);
	}

	/**
	 * Converts the given value to a {@link TimeZone} or reports an error, if this is not possible.
	 *
	 * <p>
	 * The value may be a {@link TimeZone} instance, a {@link Calendar} (whose
	 * {@link Calendar#getTimeZone()} is used), or a zone-id {@link String}. Two zone-ids are treated
	 * specially: {@value #SYSTEM_TIME_ZONE} resolves to the application's
	 * {@link TimeZones#systemTimeZone()}, and {@value #USER_TIME_ZONE} resolves to the current user's
	 * {@link ThreadContext#getTimeZone()}.
	 * </p>
	 *
	 * @param context
	 *        The {@link SearchExpressionPart} context in which the evaluation occurs (for error
	 *        reporting).
	 */
	static TimeZone asTimeZone(SearchExpressionPart context, Object self) {
		if (self instanceof TimeZone) {
			return (TimeZone) self;
		}
		if (self instanceof Calendar) {
			return ((Calendar) self).getTimeZone();
		}
		if (self instanceof String) {
			String id = (String) self;
			switch (id) {
				case SYSTEM_TIME_ZONE:
					return TimeZones.systemTimeZone();
				case USER_TIME_ZONE:
					return ThreadContext.getTimeZone();
				default:
					return TimeZone.getTimeZone(id);
			}
		}

		throw new TopLogicException(I18NConstants.ERROR_NOT_A_TIME_ZONE__VAL_EXPR.fill(self, context));
	}

	/**
	 * Zone-id accepted by {@link #asTimeZone(Object)} that resolves to the application's
	 * {@link TimeZones#systemTimeZone()}.
	 */
	String SYSTEM_TIME_ZONE = "system";

	/**
	 * Zone-id accepted by {@link #asTimeZone(Object)} that resolves to the current user's
	 * {@link ThreadContext#getTimeZone()}.
	 */
	String USER_TIME_ZONE = "user";

	/**
	 * Converts the given value to a {@link ResKey}.
	 * 
	 * @param value
	 *        The value to convert to {@link ResKey} instance; either a {@link ResKey},
	 *        <code>null</code>, or a {@link String}.
	 * @param expression
	 *        The expression representing the given value, never <code>null</code>.
	 * @return A {@link ResKey} for the given value.
	 */
	static ResKey asResKeyNotNull(Object value, SearchExpressionPart expression) {
		if (value == null) {
			return ResKey.text(null);
		}
		ResKey result = asResKey(value);
		if (result == null) {
			throw new TopLogicException(I18NConstants.ERROR_NOT_A_RES_KEY__VALUE__EXPR.fill(value, expression));
		}
		return result;
	}

	/**
	 * Converts the given value to a {@link ResKey}.
	 * 
	 * @param value
	 *        The value to convert to {@link ResKey} instance; either a {@link ResKey},
	 *        <code>null</code>, or a {@link String}.
	 * @return A {@link ResKey} for the given value, or <code>null</code> for <code>null</code>.
	 */
	static ResKey asResKey(Object value) {
		if (value instanceof ResKey) {
			return (ResKey) value;
		}
		if (value instanceof String) {
			return ResKey.text((String) value);
		}
		return null;
	}

	/**
	 * Converts the given value to a {@link ThemeImage}.
	 * 
	 * @param value
	 *        The value to convert to {@link ThemeImage} instance; either a {@link ThemeImage},
	 *        <code>null</code>, a {@link String} with the encoded form of an image, or an object
	 *        whose icon is used.
	 * @return A {@link ThemeImage} for the given value.
	 */
	static ThemeImage asImage(Object value) {
		if (value == null) {
			return ThemeImage.none();
		}
		return asImageOptional(value);
	}

	/**
	 * Converts the given value to a {@link ThemeImage}.
	 * 
	 * @param value
	 *        The value to convert to {@link ThemeImage} instance; either a {@link ThemeImage},
	 *        <code>null</code>, a {@link String} with the encoded form of an image, image data
	 *        (see {@link ThemeImage#data(BinaryDataSource)}), or an object whose icon is used.
	 * @return A {@link ThemeImage} for the given value, <code>null</code> for <code>null</code>.
	 */
	static ThemeImage asImageOptional(Object value) {
		if (value == null) {
			return null;
		}
		if (value instanceof ThemeImage) {
			return (ThemeImage) value;
		}
		if (value instanceof String) {
			return ThemeImage.internalDecode((String) value);
		}
		if (value instanceof BinaryDataSource data) {
			return ThemeImage.data(data);
		}
		return MetaResourceProvider.INSTANCE.getImage(value, Flavor.DEFAULT);
	}

	/**
	 * The identifier of the factory that re-creates this expression from its transformed parts.
	 */
	default Object getId() {
		return getClass();
	}

	/**
	 * Returns a {@link Locale}, either from the arguments or the session locale.
	 * <p>
	 * When the array is not large enough or the locale argument is null, the session locale is
	 * used.
	 * </p>
	 * 
	 * @see #asLocale(Object)
	 */
	static Locale asLocaleNullable(Object locale) {
		if (locale == null) {
			return TLContext.getLocale();
		}
		return asLocale(locale);
	}

	/**
	 * Converts the given value to a {@link Locale}.
	 * 
	 * @param lang
	 *        The value to convert to a locale: Either a {@link Locale} (then only its
	 *        {@link Locale#getLanguage() language} is used) or a {@link #asString(Object) string}.
	 */
	static Locale asLocale(Object lang) {
		String language;
		if (lang instanceof Locale) {
			language = ((Locale) lang).getLanguage();
		} else {
			language = asString(lang);
		}
		return ResourcesModule.localeFromString(language);
	}

}
