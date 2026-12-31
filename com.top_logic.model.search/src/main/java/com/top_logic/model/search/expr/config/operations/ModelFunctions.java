/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations;

import static com.top_logic.model.search.expr.I18NConstants.CREATE_PERMISSION_DENIED__TYPE;
import static com.top_logic.model.search.expr.I18NConstants.ERROR_NOT_AN_ENUM__VALUE__EXPR;
import static com.top_logic.model.search.expr.I18NConstants.ERROR_NO_PERSISTENT_OBJECT_OF_TRANSIENT_TYPE__TYPE;
import static com.top_logic.model.search.expr.SearchExpression.*;
import static com.top_logic.model.search.expr.WithFlatMapSemantics.*;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.NamedConstant;
import com.top_logic.basic.config.ConfigUtil;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.element.meta.AttributePreload;
import com.top_logic.element.meta.TypeSpec;
import com.top_logic.element.model.copy.CopyOperation;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.model.TLAssociationEnd;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLFormObjectBase;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.TLType;
import com.top_logic.model.export.AccessContext;
import com.top_logic.model.export.Preloader;
import com.top_logic.model.impl.TransientObjectFactory;
import com.top_logic.model.search.expr.BoundFunction;
import com.top_logic.model.search.expr.DynamicAll;
import com.top_logic.model.search.expr.DynamicGet;
import com.top_logic.model.search.expr.DynamicInstanceOf;
import com.top_logic.model.search.expr.DynamicReferers;
import com.top_logic.model.search.expr.DynamicSet;
import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.FunctionCall;
import com.top_logic.model.search.expr.Literal;
import com.top_logic.model.search.expr.ReadDenied;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.SearchExpressionFactory;
import com.top_logic.model.search.expr.SideEffect;
import com.top_logic.model.search.expr.Update;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.interpreter.ConstantFolding;
import com.top_logic.model.security.DeleteRight;
import com.top_logic.model.security.DiscoverRight;
import com.top_logic.model.security.ModelAccessRights;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.TLContext;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * TL-Script functions accessing business objects and their model.
 */
@ScriptPrefix("")
public class ModelFunctions extends TLScriptFunctions {

	/**
	 * Creates a new object of the specified type. As an optional context, another object can be
	 * specified in whose logical context the new object will be created. This context object is
	 * available when calculating default values of attributes of the newly created object.
	 *
	 * <p>
	 * Typically, the object in whose composition reference the newly created object will be stored
	 * should be passed as the context. When creating a tree structure, the parent node has a
	 * composition reference "children", in which a newly created child node will be stored after
	 * creation. So when creating the child node, the parent node should be given as a context
	 * object.
	 * </p>
	 *
	 * <pre>new(`my.module:MyClass`)</pre>
	 *
	 * <p>
	 * <b>Output:</b> Creates an object of type <code>my.module:MyClass</code>.
	 * </p>
	 *
	 * @param type
	 *        The object type from which a new object is to be created. Type: Object type.
	 * @param context
	 *        The object in whose context the creation takes place. Can be used for standard value
	 *        calculations for attributes.
	 * @param transientObject
	 *        Whether a transient object should be created. Transient objects are only visible locally in
	 *        the user's session and cannot be stored in the reference of a persistent object. Conversely,
	 *        however, a transient object can reference normal persistent objects in its references. An
	 *        object of a transient type (e.g. of a module created with
	 *        <code>modelInstantiateModule()</code>) is always transient; <code>false</code> is rejected for
	 *        it. Type: Boolean. Default: <code>true</code> for a transient type, otherwise
	 *        <code>false</code>.
	 * @return The newly created object of type <code>my.module:MyType</code>.
	 */
	@Label("Object creation")
	@Effect(SideEffect.DATABASE)
	@Unfiltered
	@Name("new")
	public static TLObject newObject(@Mandatory Object type, Object context, @Name("transient") Object transientObject,
			@UsesSecurity boolean withSecurity) {
		TLClass objectType = (TLClass) asStructuredTypeNonNull(type, argument(0));
		TLObject container = asTLObject(CALL, context);
		if (isTransient(objectType, transientObject)) {
			return TransientObjectFactory.INSTANCE.createObject(objectType, container);
		}
		if (withSecurity
			&& !ModelAccessRights.getInstance().isAllowedCreate(TLContext.currentUser(), objectType, container)) {
			throw new TopLogicException(CREATE_PERMISSION_DENIED__TYPE.fill(objectType));
		}
		return ModelService.getInstance().getFactory().createObject(objectType, container);
	}

	private static boolean isTransient(TLClass type, Object requested) {
		if (requested == null) {
			return type.tTransient();
		}
		boolean result = asBoolean(requested);
		if (!result && type.tTransient()) {
			throw new TopLogicException(ERROR_NO_PERSISTENT_OBJECT_OF_TRANSIENT_TYPE__TYPE.fill(type));
		}
		return result;
	}

	/**
	 * Deletes the given <code>object</code> or the given set of objects.
	 *
	 * <p>
	 * Only business objects can be deleted. If the delete function is called on a primitive value
	 * like a string, an error will be generated. For simplicity, it is allowed to call
	 * <code>delete()</code> on <code>null</code>. Such a call has no effect.
	 * </p>
	 *
	 * <p>
	 * <b>Deletion of a set</b>
	 * </p>
	 *
	 * <pre>all(`my.module:MyType`)
	 *   .filter(x -&gt; $x.get(`my.module:MyType#myProp`) &lt; 5)
	 *   .delete()</pre>
	 *
	 * <p>
	 * <b>Output:</b> None
	 * </p>
	 *
	 * <p>
	 * Deletes all objects from <code>`my.module:MyType`</code>, whose value in <code>myProp</code>
	 * is less than 5.
	 * </p>
	 *
	 * @param object
	 *        A single or a set of objects to be deleted. Type: Business object/set.
	 */
	@Label("Deletion")
	@Effect(SideEffect.DATABASE)
	public static void delete(@Mandatory Object object, @UsesSecurity boolean withSecurity) {
		if (object instanceof Collection<?> collection) {
			List<TLObject> objects = collection.stream()
				.filter(TLObject.class::isInstance)
				.map(TLObject.class::cast)
				.toList();
			if (withSecurity) {
				objects.forEach(DeleteRight::checkDeletePermission);
			}
			KBUtils.deleteAll(objects);
			return;
		}
		TLObject single = asTLObject(CALL, object);
		if (single != null) {
			if (withSecurity) {
				DeleteRight.checkDeletePermission(single);
			}
			single.tDelete();
		}
	}

	private static final NamedConstant COPY_OPERATION = new NamedConstant("copyOperation");

	/**
	 * Creates a deep copy of the object or a simple copy of the value <code>orig</code>.
	 *
	 * <p>
	 * In a deep copy of an object, all objects reachable via composition references are also copied.
	 * Other references in the copied object graph are transposed to objects in the new graph if they
	 * pointed in the original graph to an object that was copied along with the copy operation.
	 * </p>
	 *
	 * <p>
	 * <b>Object copy</b>
	 * </p>
	 *
	 * <pre>{
	 *    a = new(`my.module:MyClass`);
	 *    $a.set(`my.module:MyClass#name`, "orig");
	 *    b = $a.copy();
	 *    $b.set(`my.module:MyClass#name`, "copy");
	 *    list($a, $b);
	 * }</pre>
	 *
	 * <p>
	 * <b>Output:</b> Outputs a list with the original and the copied object: [orig, copy]
	 * </p>
	 *
	 * <p>
	 * <b>Object list copy</b>
	 * </p>
	 *
	 * <pre>{
	 *    a = new(`my.module:MyClass`);
	 *    b = new(`my.module:MyClass`);
	 *    list = list($a, $b);
	 *    $list.copy();
	 * }</pre>
	 *
	 * <p>
	 * <b>Output:</b> A list of copies of the objects <code>a</code> and <code>b</code>.
	 * </p>
	 *
	 * <p>
	 * <b>Value copy</b>
	 * </p>
	 *
	 * <pre>{
	 *    a = 5;
	 *    b = $a.copy();
	 *    list($a, $b);
	 * }</pre>
	 *
	 * <p>
	 * <b>Output:</b> A list of values [5, 5] - one time the original number and one time the copied
	 * one.
	 * </p>
	 *
	 * <p>
	 * <b>Persisting a draft</b>
	 * </p>
	 *
	 * <pre>{
	 *    draft = new(`my.module:Ticket`, transient: true);
	 *    $draft.set(`my.module:Ticket#title`, "Printer broken");
	 *    $draft.copy(context: $p, transient: false, skipTransactionDefaults: true);
	 * }</pre>
	 *
	 * <p>
	 * <b>Output:</b> A persistent ticket in the context <code>p</code> with the title of the draft,
	 * e.g. as edited in a create dialog. An attribute with a sequence number as default value
	 * receives the next number of the sequence, although the transient draft has no number.
	 * </p>
	 *
	 * @param orig
	 *        The object or value to be copied. Type: Number/string/boolean/business object/set.
	 * @param context
	 *        The context object that will be passed when creating the top-level copy (from
	 *        <code>orig</code>).
	 * @param filter
	 *        Decides whether a particular property should be copied along from the source graph. The filter
	 *        function receives three arguments.
	 *
	 *        <ul>
	 *        <li>The attribute to copy.</li>
	 *        <li>The value to copy.</li>
	 *        <li>The object to copy from the source graph.</li>
	 *        </ul>
	 *
	 *        <p>
	 *        If the decision is <code>true</code>, the attribute is copied from the source object to the
	 *        target object. If the attribute is a primitive property, the value is copied directly to the
	 *        target object. If the attribute is a reference, that reference is either copied directly, or
	 *        rewritten into the target graph, depending on whether the source object was copied in the copy
	 *        operation or not. If the attribute is a composition, a deep copy of the origin object is made.
	 *        </p>
	 *
	 *        <p>
	 *        If the decision is <code>false</code>, the attribute remains uninitialized in the target
	 *        object. In this case, the constructor function could calculate a default value for this
	 *        attribute and set it together with the construction. Default: <code>attribute -&gt; orig -&gt;
	 *        context -&gt; true</code>.
	 *        </p>
	 * @param constructor
	 *        A function that takes an object from the source graph and returns an (uninitialized) copy of
	 *        that object. The function receives three arguments:
	 *
	 *        <ul>
	 *        <li>The original object to be copied.</li>
	 *        <li>The reference by which the original object is linked to its context (<code>null</code>,
	 *        for the the top-level object).</li>
	 *        <li>The context object that holds the original object to be copied in its context
	 *        reference.</li>
	 *        </ul>
	 *
	 *        <p>
	 *        If the constructor function <code>null</code>, an object of the same type as the original is
	 *        created. Default: <code>orig -&gt; reference -&gt; context -&gt; null</code>.
	 *        </p>
	 * @param transientCopy
	 *        Whether the copy should create a transient object. This option is only relevant if no const
	 *        function is specified. If nothing is specified (<code>null</code>), transient objects are
	 *        copied as transient and persistent ones as persistent. Transient objects are visible only
	 *        locally in the user's session and cannot be stored in the reference of a persistent object.
	 *        Conversely, however, a transient object can reference normal persistent objects in its
	 *        references.
	 * @param skipTransactionDefaults
	 *        Whether a persistent copy keeps the default values computed in the transaction creating it
	 *        (e.g. a sequence number or a default value of an expression evaluated in the transaction)
	 *        instead of receiving the value of the original. With <code>true</code>, such attributes are
	 *        not copied, regardless of the <code>filter</code>. A transient object never receives such
	 *        default values, so this option is required to persist a transient draft without losing them. A
	 *        transient copy receives the value of the original in any case.
	 * @return Depending on the type of <code>x</code> the following is returned by the function:
	 *
	 *         <ul>
	 *         <li><b>Reference to a business object:</b> a deep copy of this object.</li>
	 *         <li><b>list:</b> a list in which all business objects are replaced by deep copies.</li>
	 *         <li><b>all other values:</b> the value itself.</li>
	 *         </ul>
	 *
	 *         <p>
	 *         Type: Number/string/boolean/business object/set.
	 *         </p>
	 */
	@Label("Object copy")
	@Effect(SideEffect.DATABASE)
	@Unfiltered
	@ResultType(ofArgument = 0)
	public static Object copy(@Mandatory Object orig, Object context, BoundFunction filter, BoundFunction constructor,
			@Name("transient") Boolean transientCopy, boolean skipTransactionDefaults, EvalContext definitions,
			@UsesSecurity boolean withSecurity) {
		CopyOperation outerOperation = (CopyOperation) definitions.getVarOrNull(COPY_OPERATION);
		CopyOperation operation =
			outerOperation == null ? CopyOperation.initial() : CopyOperation.nested(outerOperation);
		definitions.defineVar(COPY_OPERATION, operation);
		try {
			if (context != null) {
				operation.setContext(asTLObject(CALL, context), null);
			}
			if (filter != null) {
				operation.setFilter((part, value, copyContext) -> asBoolean(filter.applyAll(part, value, copyContext)));
			}
			if (constructor != null) {
				operation.setConstructor((source, reference, copyContext) -> asTLObject(argument(3),
					constructor.applyAll(source, reference, copyContext)));
			}
			operation.setTransient(transientCopy);
			operation.withSecurity(withSecurity);
			operation.skipTransactionDefaults(skipTransactionDefaults);

			Object result = evalPotentialFlatMap(orig, value -> copyValue(value, operation));
			operation.finish();
			return result;
		} finally {
			if (outerOperation != null) {
				definitions.defineVar(COPY_OPERATION, outerOperation);
			} else {
				definitions.deleteVar(COPY_OPERATION);
			}
		}
	}

	private static Object copyValue(Object value, CopyOperation operation) {
		if (value instanceof TLObject object) {
			return operation.copyReference(object);
		} else if (value instanceof ConfigurationItem config) {
			return TypedConfiguration.copy(config);
		}
		return value;
	}

	/**
	 * Returns the value of the specified attribute from the <code>object</code>. The attribute can
	 * either be specified by an attribute literal (the normal case), or calculated dynamically by an
	 * expression.
	 *
	 * <p>
	 * In a secured evaluation only objects the current user may discover are delivered.
	 * </p>
	 *
	 * <p>
	 * <b>Missing read permission</b>
	 * </p>
	 *
	 * <p>
	 * In a secured evaluation, reading an attribute the current user may not read delivers no value,
	 * not even the empty value. Instead, the evaluation is aborted with the error &quot;You do not
	 * have the right to read this value.&quot;. The value of the access, and of everything computed
	 * from it, is undefined and not empty: <code>$x.get(`my.module:MyType#secret`) == null</code> is
	 * not <code>true</code> for an attribute that may not be read, the comparison is aborted as
	 * well. The same holds for <code>isEmpty()</code>, <code>size()</code>, negations and
	 * comparisons. <code>and</code> and <code>or</code> evaluate their operands from left to right
	 * and stop as soon as the result is known; an operand that is not evaluated does not abort.
	 * </p>
	 *
	 * <p>
	 * The abort is caught at the following points of a script:
	 * </p>
	 *
	 * <ul>
	 * <li>{@link CollectionFunctions#filter filter()} drops the element whose predicate reads a value
	 * that may not be
	 * read.</li>
	 * <li>{@link CollectionFunctions#map map()}, {@link CollectionFunctions#flatMap flatMap()},
	 * {@link StructFunctions#groupBy groupBy()} and
	 * {@link StructFunctions#indexBy indexBy()} drop the element for which their function reads a value
	 * that may not be
	 * read: the mapping function of <code>map()</code> and <code>flatMap()</code>, the key function
	 * of <code>groupBy()</code>, the key and the value function of <code>indexBy()</code>. The
	 * mapping function of <code>groupBy()</code> is applied to a whole group and does not catch the
	 * abort.</li>
	 * <li>An attribute access on a list (<code>$list.get(`my.module:MyType#secret`)</code>) drops
	 * the elements whose attribute may not be read.</li>
	 * <li>{@link LogicFunctions#tryExpr try()} calls its catch function with this message.</li>
	 * <li>A part <code>{...}</code> of an HTML template shows the placeholder <code>*****</code>
	 * instead of the value.</li>
	 * </ul>
	 *
	 * <p>
	 * Functions with side effects such as {@link CollectionFunctions#foreach foreach()} or
	 * <code>set()</code> do not catch
	 * the abort, so that no write is silently skipped. If the abort is not caught within the script,
	 * the application decides depending on the use of the script: a display (e.g. label, tooltip, a
	 * script column of a table of a view) shows <code>*****</code>, a script column of a table of
	 * the classic user interface shows an empty cell, a channel of a view holds no value, the rows
	 * of a table or list, the options of a selection and the children of a tree node computed by the
	 * script are empty, a condition (e.g. whether a command is executable or a view is visible)
	 * counts as not fulfilled, and a command started in the user interface is aborted, its changes
	 * are rolled back and the user gets this message. A request to a REST service whose script reads
	 * the value is answered with the status 403 (Forbidden) and this message; its changes are rolled
	 * back. If building a part of a view fails nevertheless, the part shows this message instead of
	 * its contents.
	 * </p>
	 *
	 * <p>
	 * If an attribute that may not be read should be treated as empty, check the permission
	 * explicitly with {@link AccessFunctions#canReadAttribute canReadAttribute()}:
	 * <code>if($x.canReadAttribute(`my.module:MyType#secret`), $x.get(`my.module:MyType#secret`),
	 * null)</code>.
	 * </p>
	 *
	 * <p>
	 * <b>Single read of an attribute</b>
	 * </p>
	 *
	 * <pre>{
	 *    element = new(`my.module:MyType`);
	 *    $element.set(`my.module:MyType#myAttr`, "test");
	 *    $element.get(`my.module:MyType#myAttr`);
	 * }</pre>
	 *
	 * <p>
	 * <b>Output:</b> test
	 * </p>
	 *
	 * <p>
	 * <b>Searching for specific objects</b>
	 * </p>
	 *
	 * <pre>all(`my.module:MyType`).filter(element -&gt; $element.get(`my.module:MyType#myAttr`).isStringEqual("test"))</pre>
	 *
	 * <p>
	 * <b>Output:</b> Objects with the attribute value <code>test</code> for <code>myAttr</code>.
	 * </p>
	 *
	 * @param object
	 *        An object whose attribute is to be determined.
	 * @param attribute
	 *        Attribute literal representing the attribute being searched for. Type: String. Dynamically
	 *        calculated attribute. Type: Number/string/boolean/business object/set/function.
	 * @return The value of the attribute of the given object.
	 */
	@Label("Read attribute")
	public static SearchExpression get(@Mandatory SearchExpression object, @Mandatory SearchExpression attribute,
			Expr call) throws ConfigurationException {
		return attribute instanceof Literal
			? SearchExpressionFactory.access(object, part(attribute, call), true)
			: new FunctionCall(DynamicGet.INSTANCE, new SearchExpression[] { object, attribute }, true);
	}

	/**
	 * Updates the value of the <code>attribute</code> of the <code>object</code> to
	 * <code>value</code>.
	 *
	 * <p>
	 * The value is replaced as a whole, including elements the user may not discover; these are
	 * removed as well. To change single elements, use <code>add</code> and <code>remove</code>,
	 * which keep all other elements. For example, <code>$o.set(`$attr`,
	 * $o.get(`$attr`).concat($x))</code> removes all elements the user cannot discover, since they
	 * are not part of the value the script sees. A reference can only be set to objects the user may
	 * discover (or that are already referenced).
	 * </p>
	 *
	 * <p>
	 * An attribute of type <code>tl.model.search:Expr</code> is set to the source code of the
	 * expression as string, e.g. <code>$o.set(`my.module:MyClass#formula`, "x -&gt; $x *
	 * 10")</code>. A function value such as <code>x -&gt; $x * 10</code> cannot be stored, since it
	 * has no source code and may depend on variables of the script that created it.
	 * </p>
	 *
	 * <pre>{
	 *    a = new(`my.module:MyClass`);
	 *    $a.set(`my.module:MyClass#name`, "newName");
	 * }</pre>
	 *
	 * <p>
	 * <b>Output:</b> Creates a new object and changes the value of the attribute <code>name</code>
	 * to "newName".
	 * </p>
	 *
	 * @param object
	 *        An object whose attribute value is to be set.
	 * @param attribute
	 *        An attribute literal defining the attribute to be set. Type: String.
	 * @param value
	 *        The new value of the attribute. Type: Number/string/boolean/business object/set.
	 * @return Always <code>null</code>.
	 */
	@Label("Set attribute value")
	public static SearchExpression set(@Mandatory SearchExpression object, @Mandatory SearchExpression attribute,
			@Mandatory SearchExpression value, Expr call) throws ConfigurationException {
		return attribute instanceof Literal
			? SearchExpressionFactory.update(object, part(attribute, call), value, true)
			: new FunctionCall(DynamicSet.INSTANCE, new SearchExpression[] { object, attribute, value }, true);
	}

	private static TLStructuredTypePart part(SearchExpression literal, Expr call) throws ConfigurationException {
		return literal(TLStructuredTypePart.class, literal, I18NConstants.ERROR_EXPECTED_TYPE_PART_LITERAL__EXPR, call);
	}

	private static <T> T literal(Class<T> expectedType, SearchExpression argument, ResKey1 problem, Expr call)
			throws ConfigurationException {
		if (!(argument instanceof Literal literal)) {
			throw error(I18NConstants.ERROR_LITERAL_ARGUMENT__EXPR, call);
		}
		if (!expectedType.isInstance(literal.getValue())) {
			throw error(problem, call);
		}
		return expectedType.cast(literal.getValue());
	}

	/**
	 * <b>Syntax</b>
	 *
	 * <pre>$object.transient()</pre>
	 *
	 * <p>
	 * Checks whether an object has been created as transient. Transient objects are only visible
	 * locally in the user's session and cannot be saved in a reference to a persistent object.
	 * </p>
	 *
	 * <p>
	 * <b>Transient objects</b>
	 * </p>
	 *
	 * <pre>{
	 *     object = new(`my.module:MyClass`, transient: true);
	 *     $object.transient();
	 * }</pre>
	 *
	 * <p>
	 * <b>Output:</b> <code>true</code>
	 * </p>
	 *
	 * <p>
	 * <b>Persistent objects</b>
	 * </p>
	 *
	 * <pre>{
	 *     object = new(`my.module:MyClass`);
	 *     $object.transient();
	 * }</pre>
	 *
	 * <p>
	 * <b>Output:</b> <code>false</code>
	 * </p>
	 *
	 * @param input
	 *        The object to be tested.
	 * @return <code>true</code> if the object is transient.
	 */
	@Label("Test for transient")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@Name("transient")
	public static Boolean isTransient(@Mandatory TLObject input) {
		return input == null ? null : Boolean.valueOf(input.tTransient());
	}

	/**
	 * Appends a <code>value</code> to a set attribute <code>attr</code> of an <code>object</code>.
	 *
	 * <p>
	 * Can also be done with the {@link #set set()} function by concatenating the old set of
	 * attributes with the new value:
	 * </p>
	 *
	 * <pre>$object.set(`$attr`, concat(object.get(`$attr`).subList(0, $index), $value, object.get(`$attr`).subList($index)))</pre>
	 *
	 * <p>
	 * Elements of the attribute the user may not discover are kept. The <code>index</code> refers to
	 * the list the user sees (without the elements the user may not discover). The added values must
	 * be objects the user may discover.
	 * </p>
	 *
	 * <p>
	 * <b>Insert new child</b>
	 * </p>
	 *
	 * <pre>{
	 *    parent = new(`my.module:MyType`);
	 *    child = new(`my.module:MyType`);
	 *    $parent.add(`my.module:MyType#children`, $child);
	 *    $parent.get(`my.module:MyType#children`);
	 * }</pre>
	 *
	 * <p>
	 * <b>Output:</b> A set with the element [child].
	 * </p>
	 *
	 * <p>
	 * After two objects have been created, one object has been added to the other as a child.
	 * </p>
	 *
	 * <p>
	 * <b>Insert new child at index</b>
	 * </p>
	 *
	 * <pre>{
	 *    parent = new(`my.module:MyType`);
	 *    child1 = new(`my.module:MyType`);
	 *    child2 = new(`my.module:MyType`);
	 *    child3 = new(`my.module:MyType`);
	 *    $parent.add(`my.module:MyType#children`, $child1);
	 *    $parent.add(`my.module:MyType#children`, $child3);
	 *    $parent.add(`my.module:MyType#children`, 1, $child2);
	 *    $parent.get(`my.module:MyType#children`);
	 * }</pre>
	 *
	 * <p>
	 * <b>Output:</b> A set with the elements [child1, child2, child3].
	 * </p>
	 *
	 * <p>
	 * The object <code>child2</code> is inserted by specifying the index between <code>child1</code>
	 * and <code>child3</code>.
	 * </p>
	 *
	 * @param object
	 *        The object to which a new value in an attribute should be added.
	 * @param attr
	 *        The attribute literal of the attribute to which a value is to be added. The attribute must be
	 *        a set. Attributes with only single values will generate an error message, since nothing can be
	 *        added, only set (cf. {@link #set Set attribute value}). Type: String.
	 * @param index
	 *        The position in the set attribute where the new value is to be inserted, a number. If no value
	 *        follows this argument, it is the value to add itself: It is inserted at the end of the set.
	 * @param value
	 *        The new value to add to the object's attribute. Type: Number/string/boolean/business
	 *        object/set.
	 */
	@Label("Insert into attribute value")
	@Effect(SideEffect.DATABASE)
	@CallDependent(AtMostOneIndex.class)
	public static void add(@Mandatory Object object, @Mandatory Object attr, @Mandatory Object index,
			@UsesSecurity boolean withSecurity, Object... value) {
		TLObject target = asTLObjectNonNull(CALL, object);
		TLStructuredTypePart part = asTypePart(argument(1), attr);
		if (withSecurity) {
			Update.checkWritePermission(target, part);
		}

		List<?> oldValue = asList(target.tValue(part));
		int position;
		Collection<?> insertion;
		if (value.length == 0) {
			position = oldValue.size();
			insertion = asCollection(index);
		} else {
			position = asInt(CALL, index);
			insertion = asCollection(value[0]);
			if (withSecurity) {
				position = storedIndex(oldValue, position);
			}
		}
		if (withSecurity) {
			DiscoverRight.checkNewTargets(target, part, insertion);
		}

		List<Object> added = new ArrayList<>(insertion);
		if (!part.isBag()) {
			Set<Object> existing = new HashSet<>(oldValue);
			added.removeIf(element -> !existing.add(element));
		}
		if (!added.isEmpty()) {
			List<Object> newValue = new ArrayList<>(oldValue.size() + added.size());
			newValue.addAll(oldValue.subList(0, position));
			newValue.addAll(added);
			newValue.addAll(oldValue.subList(position, oldValue.size()));
			target.tUpdate(part, newValue);
		}
	}

	/**
	 * Translates an index into the list of discoverable elements to the index in the stored list.
	 *
	 * @param stored
	 *        The stored value including elements the current user cannot discover.
	 * @param visibleIndex
	 *        The insertion index in the list of discoverable elements.
	 * @return The insertion index in the stored list.
	 */
	private static int storedIndex(List<?> stored, int visibleIndex) {
		int visible = 0;
		for (int n = 0; n < stored.size(); n++) {
			if (DiscoverRight.isDiscoverable(stored.get(n))) {
				if (visible == visibleIndex) {
					return n;
				}
				visible++;
			}
		}
		return stored.size();
	}

	/** {@link CallProperties} of the function <code>add</code>: The value may have an index before it. */
	public static final class AtMostOneIndex implements CallProperties {

		private static final int MAX_ARGUMENTS = 4;

		@Override
		public void check(Expr call, SearchExpression[] arguments) throws ConfigurationException {
			if (arguments.length > MAX_ARGUMENTS) {
				throw new ConfigurationException(
					I18NConstants.ERROR_AT_MOST_ARGUMENTS_EXPECTED__CNT_EXPR.fill(MAX_ARGUMENTS, source(call)), null, null);
			}
		}

		@Override
		public boolean canEvaluateAtCompileTime(Object[] arguments) {
			return false;
		}
	}

	/**
	 * Removes a value <code>toRemove</code> from a quantity-valued attribute <code>property</code> of the
	 * object <code>object</code>.
	 *
	 * <p>
	 * <b>Remove individual value</b>
	 * </p>
	 *
	 * <pre>{
	 *    obj = new(`my.module:MyType`);
	 *    $obj.add(`my.module:MyType#items`, 'item1');
	 *    $obj.add(`my.module:MyType#items`, 'item2');
	 *    $obj.add(`my.module:MyType#items`, 'item3');
	 *    $obj.remove(`my.module:MyType#items`, 'item2');
	 *    $obj.get(`my.module:MyType#items`);
	 * }</pre>
	 *
	 * <p>
	 * <b>Output:</b> A list with the elements <code>['item1', 'item3']</code>.
	 * </p>
	 *
	 * <p>
	 * After an object with three values was created, the value 'item2' was removed from the list.
	 * </p>
	 *
	 * <p>
	 * <b>Remove multiple values at the same time</b>
	 * </p>
	 *
	 * <pre>{
	 *    obj = new(`my.module:MyType`);
	 *    $obj.add(`my.module:MyType#tags`, 'important');
	 *    $obj.add(`my.module:MyType#tags`, 'urgent');
	 *    $obj.add(`my.module:MyType#tags`, 'review');
	 *    $obj.add(`my.module:MyType#tags`, 'pending');
	 *    $obj.remove(`my.module:MyType#tags`, ['urgent', 'pending']);
	 *    $obj.get(`my.module:MyType#tags`);
	 * }</pre>
	 *
	 * <p>
	 * <b>Output: </b>A list with the elements <code>['important', 'review']</code>.
	 * </p>
	 *
	 * <p>
	 * The values 'urgent' and 'pending' were removed from the list at the same time.
	 * </p>
	 *
	 * <p>
	 * <b>Remove non-existent value</b>
	 * </p>
	 *
	 * <pre>{
	 *    obj = new(`my.module:MyType`);
	 *    $obj.add(`my.module:MyType#items`, 'item1');
	 *    $obj.add(`my.module:MyType#items`, 'item2');
	 *    $obj.remove(`my.module:MyType#items`, 'nonexistent');
	 *    $obj.get(`my.module:MyType#items`);
	 * }</pre>
	 *
	 * <p>
	 * <b>Output: </b>A list with the elements <code>['item1', 'item2']</code>.
	 * </p>
	 *
	 * <p>
	 * The attempt to remove a non-existent value does not change the list and does not generate an
	 * error.
	 * </p>
	 *
	 * @param object
	 *        The object from which a value is to be removed from an attribute. Type: Subject object.
	 * @param property
	 *        The attribute literal of the attribute from which a value is to be removed. Type: Character
	 *        string.
	 * @param toRemove
	 *        The value or the set of values to be removed from the attribute of the object. If a set is
	 *        specified, all contained values are removed. Type: Number/character string/truth
	 *        value/object/quantity.
	 */
	@Label("Remove attribute value")
	@Effect(SideEffect.DATABASE)
	public static void remove(@Mandatory Object object, @Mandatory Object property, @Mandatory Object toRemove,
			@UsesSecurity boolean withSecurity) {
		TLObject target = asTLObjectNonNull(CALL, object);
		TLStructuredTypePart part = asTypePart(argument(1), property);
		if (withSecurity) {
			Update.checkWritePermission(target, part);
		}

		Set<?> removed = asSet(toRemove);
		if (!removed.isEmpty()) {
			List<Object> newValue = new ArrayList<>(asList(target.tValue(part)));
			newValue.removeIf(removed::contains);
			target.tUpdate(part, newValue);
		}
	}

	/**
	 * Returns the type of the <code>object</code>.
	 *
	 * <p>
	 * <b>Simple type query</b>
	 * </p>
	 *
	 * <pre>{
	 *    object= new(`my.module:MyClass`);
	 *    $object.type();
	 * }</pre>
	 *
	 * <p>
	 * <b>Output:</b> <code>my.module:MyType</code>
	 * </p>
	 *
	 * <p>
	 * <b>Type comparison</b>
	 * </p>
	 *
	 * <pre>{
	 *    object= new(`my.module:MyClass`);
	 *    $object.type() == `my.module:MySuperClass`;
	 * }</pre>
	 *
	 * <p>
	 * <b>Output:</b> <code>false</code>
	 * </p>
	 *
	 * <p>
	 * Unlike {@link #instanceOf Instance of}, comparing with == only yields <code>true</code>, if
	 * <code>object</code> is exactly of type <code>my.module:MyType</code> and not if it is just a
	 * subtype of it.
	 * </p>
	 *
	 * @param object
	 *        The object whose type is to be determined.
	 * @return The type of the <code>object</code>.
	 */
	@Label("Object type")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@Unfiltered
	@ResultType("tl.model:TLClass")
	public static TLStructuredType type(@Mandatory Object object) {
		TLObject instance = asTLObject(CALL, object);
		return instance == null ? null : instance.tType();
	}

	/**
	 * Returns the container of the <code>object</code>. The container of an object is the object x
	 * that holds a reference to object in a composition reference.
	 *
	 * <pre>{
	 *    a = new(`my.module:MyClass`);
	 *    b = new(`my.module:MyClass`);
	 *    $a.add(`my.module:MyClass#children`, $b);
	 *    $b.container();
	 * }</pre>
	 *
	 * <p>
	 * <b>Output:</b> The object <code>a</code>.
	 * </p>
	 *
	 * <p>
	 * <code>b</code> is entered here in the reference attribute <code>children</code> of a .
	 * <code>a</code> is the container of <code>b</code>.
	 * </p>
	 *
	 * @param object
	 *        The object whose container is to be determined.
	 * @return The container of <code>object</code>. If <code>object</code> has no container, the function
	 *         return <code>null</code>.
	 */
	@Label("Find container")
	@SideEffectFree
	@Unfiltered
	@CallDependent(CallProperties.ConstantForNull.class)
	public static Object container(@Mandatory Object object, @UsesSecurity boolean withSecurity) {
		TLObject part = asTLObject(CALL, object);
		if (part == null) {
			return null;
		}
		if (withSecurity && !ModelAccessRights.getInstance().isReadAllowed(TLFormObjectBase.editedObject(part))) {
			throw ReadDenied.INSTANCE;
		}
		return discoverable(part.tContainer(), withSecurity);
	}

	/**
	 * Returns the reference attribute where <code>object</code> is stored in its container. If
	 * <code>$object.container() != null</code>, then:
	 * <code>$object.container().get($object.containerReference()).containsElement($object)</code>.
	 *
	 * <pre>{
	 *    a = new(`my.module:MyClass`);
	 *    b = new(`my.module:MyClass`);
	 *    $a.add(`my.module:MyClass#children`, $b);
	 *    $b.containerReference();
	 * }</pre>
	 *
	 * <p>
	 * <b>Output:</b> The attribute <code>`my.module:MyClass#children`</code>.
	 * </p>
	 *
	 * <p>
	 * <code>b</code> is entered here into the reference attribute <code>children</code> of
	 * <code>a</code>. <code>a</code> is the container of <code>b</code> and
	 * <code>`my.module:MyClass#children`</code> is the reference attribute in the container
	 * <code>a</code>, where <code>b</code> is stored.
	 * </p>
	 *
	 * @param object
	 *        The object for which it is to be determined in which reference attribute it is stored in the
	 *        container.
	 * @return The reference attribute in the container of <code>object</code>, where <code>object</code> is
	 *         stored.
	 */
	@Label("Find container reference")
	@SideEffectFree
	@Unfiltered
	@CallDependent(CallProperties.ConstantForNull.class)
	public static TLReference containerReference(@Mandatory Object object) {
		TLObject part = asTLObject(CALL, object);
		return part == null ? null : part.tContainerReference();
	}

	/**
	 * Returns the attribute with the <code>name</code> of a <code>type</code>.
	 *
	 * <p>
	 * The attribute can be either a property with a primitive value type, or a reference to one or
	 * more objects of a business object type.
	 * </p>
	 *
	 * <pre>`my.module:MyType`.attribute("myAttr")</pre>
	 *
	 * <p>
	 * <b>Output:</b> The attribute with the name "myAttr" and its definition and target type.
	 * </p>
	 *
	 * <p>
	 * The returned attribute corresponds to <code>`my.module:MyType#myAttr`</code>.
	 * </p>
	 *
	 * @param type
	 *        The model type whose attribute is to be determined. Type: String.
	 * @param name
	 *        Name of the attribute searched for. Type: String.
	 * @return The attribute with information about its name, definition type and target type.
	 */
	@Label("Attribute of a type")
	@SideEffectFree
	@Unfiltered
	@CallDependent(ConstantWithoutType.class)
	@ResultType("tl.model:TLProperty")
	public static TLStructuredTypePart attribute(@Mandatory Object type, @Mandatory Object name) {
		return type instanceof TLStructuredType structuredType ? structuredType.getPart(asString(name)) : null;
	}

	/** {@link CallProperties} of {@link ModelFunctions#attribute(Object, Object)}: The model may change. */
	public static final class ConstantWithoutType implements CallProperties {
		@Override
		public boolean canEvaluateAtCompileTime(Object[] arguments) {
			return !(arguments[0] instanceof TLStructuredType);
		}
	}

	/**
	 * Gets the set of objects that reference <code>object</code> in the attribute <code>attr</code>.
	 *
	 * <p>
	 * It is equivalent to the inverse function of {@link #get get()} when it returns a list of
	 * referenced objects.
	 * </p>
	 *
	 * <p>
	 * In a secured evaluation only objects the current user may discover are delivered.
	 * </p>
	 *
	 * <p>
	 * Not every reference can be navigated backwards: for a computed or query-based reference,
	 * <code>referers()</code> fails with an error. {@link #referersSupported referersSupported()} tells
	 * in advance
	 * whether a reference can be navigated backwards. For a reference with fallback storage, the
	 * result contains the objects whose explicit value contains <code>object</code> and the objects
	 * without explicit value whose fallback value contains it.
	 * </p>
	 *
	 * <pre>{
	 *    object = all(`my.module:MyType`).filter(element -&gt; $element.get(`my.module:MyType#myAttr`).isStringEqual("test"));
	 *    $object.referers(`my.module:MyType#myAttr`);
	 * }</pre>
	 *
	 * <p>
	 * <b>Output:</b> A list of all objects that reference the object named "test" in the
	 * <code>myAttr</code> attribute.
	 * </p>
	 *
	 * @param object
	 *        The object for which to check which other objects reference it in <code>attr</code>.
	 * @param attr
	 *        The attribute literal in which <code>object</code> should be referenced. Type: String.
	 * @return A set of objects referencing <code>object</code> in <code>attr</code>.
	 */
	@Label("Find references")
	public static SearchExpression referers(@Mandatory SearchExpression object, @Mandatory SearchExpression attr,
			Expr call) throws ConfigurationException {
		if (attr instanceof Literal) {
			if (!(part(attr, call) instanceof TLReference reference)) {
				throw error(I18NConstants.ERROR_EXPECTED_REFERENCE_LITERAL__EXPR, call);
			}
			return SearchExpressionFactory.referers(object, reference, true);
		}
		return new FunctionCall(DynamicReferers.INSTANCE, new SearchExpression[] { object, attr }, true);
	}

	/**
	 * Checks whether {@link #referers referers()} can find the objects pointing to an object through the
	 * given reference, without searching them.
	 *
	 * <p>
	 * Whether a reference can be navigated backwards depends on its storage. A computed or
	 * query-based reference cannot. For such a reference, <code>referers()</code> fails with an
	 * error instead of delivering an empty set. A script that walks over all references of the
	 * model, e.g. to replace an object in all references, skips these references with
	 * <code>referersSupported()</code>.
	 * </p>
	 *
	 * <p>
	 * <b>Replace an object in all references</b>
	 * </p>
	 *
	 * <pre>all(`tl.model:TLReference`)
	 *     .filter(r -&gt; $r.get(`tl.model:TLReference#type`) == `my.module:Item`)
	 *     .filter(r -&gt; !$r.get(`tl.model:TLReference#multiple`))
	 *     .filter(r -&gt; $r.referersSupported())
	 *     .foreach(r -&gt; $old.referers($r).foreach(u -&gt; $u.set($r, $new)))</pre>
	 *
	 * <p>
	 * <b>Output:</b> Every single-valued reference to the type <code>my.module:Item</code> that
	 * holds the object <code>$old</code> holds the object <code>$new</code> instead. References that
	 * cannot be navigated backwards are skipped.
	 * </p>
	 *
	 * @param reference
	 *        The reference to check. A value that is not a reference is an error. Type: Reference.
	 * @return <code>true</code> if <code>referers()</code> can navigate the reference backwards, otherwise
	 *         <code>false</code>. For <code>null</code> the result is <code>false</code>.
	 */
	@Label("Check whether references can be found")
	@SideEffectFree
	public static boolean referersSupported(@Mandatory Object reference) {
		return reference != null && asReference(argument(0), reference).supportsReferers();
	}

	/**
	 * Navigates an association.
	 *
	 * @param object
	 *        The object to start from.
	 * @param sourceEnd
	 *        Literal of the end of the association that refers to the given object.
	 * @param destinationEnd
	 *        Literal of the end of the association whose objects are the result.
	 * @return The objects at the destination end of all links of the association that refer to the given
	 *         object.
	 */
	@Label("Navigation via association tables")
	public static SearchExpression associationNavigation(@Mandatory SearchExpression object,
			@Mandatory SearchExpression sourceEnd, @Mandatory SearchExpression destinationEnd, Expr call)
			throws ConfigurationException {
		return SearchExpressionFactory.associationNavigation(object, end(sourceEnd, call), end(destinationEnd, call));
	}

	private static TLAssociationEnd end(SearchExpression literal, Expr call) throws ConfigurationException {
		return literal(TLAssociationEnd.class, literal, I18NConstants.ERROR_EXPECTED_ASSOCIATION_END_LITERAL__EXPR,
			call);
	}

	/**
	 * Checks if <code>object</code> is an instance of <code>class</code>. All subtypes of
	 * <code>class</code> are also taken into account. If <code>object</code> should correspond
	 * exactly to <code>class</code> without potential subtypes, then <code>$object.type() ==
	 * `my.module:MyType`</code> can be used (see {@link #type Object type}).
	 *
	 * <p>
	 * <b>Exact check</b>
	 * </p>
	 *
	 * <pre>{
	 *    a = new(`my.module:MyClass`);
	 *    $a.instanceOf(`my.module:MyClass`);
	 * }</pre>
	 *
	 * <p>
	 * <b>Output:</b> <code>true</code>
	 * </p>
	 *
	 * <p>
	 * <b>Check for subclasses</b>
	 * </p>
	 *
	 * <pre>{
	 *    a = new(`my.module:MyClass`);
	 *    $a.instanceOf(`my.module:MySuperClass`);
	 * }</pre>
	 *
	 * <p>
	 * <b>Output:</b> <code>true</code>
	 * </p>
	 *
	 * <p>
	 * <code>a</code> is a subtype of <code>MySuperClass</code>, so the Expression returns
	 * <code>true</code>.
	 * </p>
	 *
	 * @param object
	 *        An object for which it should be checked whether it belongs to <code>class</code> or one of
	 *        its subclasses.
	 * @param type
	 *        A class literal describing the class to be checked. Type: string.
	 * @return Whether <code>object</code> is part of <code>class</code> or one of its subclasses.
	 */
	@Label("Instance of")
	public static SearchExpression instanceOf(@Mandatory SearchExpression object,
			@Mandatory @Name("class") SearchExpression type, Expr call) throws ConfigurationException {
		return ConstantFolding.isLiteral(type)
			? SearchExpressionFactory.instanceOf(object, structuredType(type, call))
			: new FunctionCall(DynamicInstanceOf.INSTANCE, new SearchExpression[] { object, type }, true);
	}

	private static TLStructuredType structuredType(SearchExpression literal, Expr call) throws ConfigurationException {
		return literal(TLStructuredType.class, literal, I18NConstants.ERROR_EXPECTED_STRUCTURED_TYPE_LITERAL__EXPR,
			call);
	}

	/**
	 * Gets all instances of the given class.
	 *
	 * <p>
	 * In a secured evaluation only the instances the current user may discover are delivered; a
	 * count over <code>all(...)</code> counts these only.
	 * </p>
	 *
	 * <p>
	 * <b>All instances of a class</b>
	 * </p>
	 *
	 * <pre>`my.module:MyClass`</pre>
	 *
	 * <p>
	 * <b>Output:</b> A set containing all instances of the class <code>MyClass</code>.
	 * </p>
	 *
	 * @param type
	 *        The class whose instances are to be retrieved. Type: String.
	 * @return A set containing all instances of the class.
	 */
	@Label("Instances of a type")
	public static SearchExpression all(@Mandatory @Name("classLiteral") SearchExpression type, Expr call)
			throws ConfigurationException {
		return type instanceof Literal ? SearchExpressionFactory.all(structuredType(type, call))
			: new FunctionCall(DynamicAll.INSTANCE, new SearchExpression[] { type }, true);
	}

	/**
	 * Checks whether an object of type <code>objectType</code> can be assigned to a variable of type
	 * <code>variableType</code>. "Object" is not restricted to <code>TLObjects</code> but includes
	 * all types of objects, for example numbers. If <code>objectType</code> should be exactly
	 * <code>variableType</code> without potential subtypes, <code>$objectType ==
	 * $variableType</code> can be used (vgl. {@link #type Type of an object}).
	 *
	 * <pre>{
	 *    objectType = new(`my.module:MyClass`);
	 *    variableType = new(`my.module:OtherClass`);
	 *    $objectType.isCompatible($variableType);
	 * }</pre>
	 *
	 * @param objectType
	 *        The type of an object that should, for example, be stored in a variable of type
	 *        <code>variableType</code>. Type: Type.
	 * @param variableType
	 *        The type of, for example, a variable that should store <code>objectType</code>. Type: Type.
	 * @return Type: Boolean value.
	 */
	@Label("Type Compatibility")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	public static boolean isCompatible(@Mandatory Object objectType, @Mandatory Object variableType) {
		TLType type = asType(CALL, objectType);
		return TLModelUtil.isCompatibleType(asType(CALL, variableType), type);
	}

	/**
	 * Checks whether a value <code>value</code> is compatible with a target type
	 * <code>target</code>. Here, <code>target</code> can be an object type
	 * (<code>my.module:MyClass</code>), an attribute type (<code>my.module:MyClass#attribute</code>)
	 * or a primitive type (e.g. <code>`tl.core:String`</code>). For attribute types, the defined
	 * conditions such as mandatory field (mandatory) and multiple values (multiple) are also taken
	 * into account. <code>Value</code> can be a single value or a collection. In the case of
	 * collections, the system checks whether all elements contained are compatible with the target
	 * type.
	 *
	 * <pre>// Prüfung von Zahlen mit verschiedenen Typen
	 * isCompatibleValue(123, `tl.core:Integer`)  // true
	 * isCompatibleValue(123.99, `tl.core:Double`)  // true
	 *
	 * // Prüfung von Text
	 * isCompatibleValue("test", `tl.core:String`)  // true
	 * isCompatibleValue("123", `tl.core:Integer`)  // false
	 *
	 * // Prüfung von Wahrheitswerten
	 * isCompatibleValue(true, `tl.core:Boolean`)  // true
	 *
	 * // Prüfung von Objekten
	 * {
	 *   objektB = all(`test.isCompatibleValue:B`).firstElement();
	 *   isCompatibleValue($objektB, `test.isCompatibleValue:B`);  // true - Objekt passt zum eigenen Typ
	 * }
	 *
	 * // Prüfung von Listen
	 * isCompatibleValue([123, 456], `tl.core:Integer`)  // true - alle Elemente sind kompatibel
	 *
	 * // Prüfung mit Attributen (nicht-Pflichtfeld, mehrere Werte erlaubt)
	 * {
	 *   objektB = all(`test.isCompatibleValue:B`).firstElement();
	 *   isCompatibleValue([$objektB], `test.isCompatibleValue:A#nonMandatoryMultipleClassB`);  // true
	 * }
	 *
	 * // Prüfung mit Attributen (Pflichtfeld, nur ein Wert erlaubt)
	 * {
	 *   objektB = all(`test.isCompatibleValue:B`).firstElement();
	 *   isCompatibleValue($objektB, `test.isCompatibleValue:A#mandatoryNonMultipleClass`);  // true
	 *   isCompatibleValue(null, `test.isCompatibleValue:A#mandatoryNonMultipleClass`);  // false - null ist bei Pflichtfeld nicht erlaubt
	 * }</pre>
	 *
	 * @param value
	 *        The value to be checked, can be a single value or a collection.
	 * @param target
	 *        The target type with which the value should be compatible. Can be an object type (e.g.
	 *        <code>my.module:MyClass</code>), an attribute type (e.g.
	 *        <code>my.module:MyClass#attribute</code>) or a primitive type (String, Double, Boolean, etc.).
	 *        Type: type.
	 * @return <code>true</code> if the value can be used in the specified target type. This means
	 *         specifically:
	 *
	 *         <ul>
	 *         <li>For simple types (such as numbers, text): The value can be stored in this data type</li>
	 *         <li>For object types: The object is compatible with the target type</li>
	 *         <li>For attributes: The value fulfills all conditions of the attribute (e.g. mandatory field)
	 *         and matches the attribute type</li>
	 *         </ul>
	 */
	@Label("Type-value compatibility")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	public static boolean isCompatibleValue(@Mandatory Object value, @Mandatory Object target) {
		return CompatibleValue.check(value, target);
	}

	/**
	 * Resolves a model element using the fully qualified attribute name <code>partName</code>.
	 *
	 * <p>
	 * <b>Simple attribute resolution</b>
	 * </p>
	 *
	 * <pre>{
	 * moduleName = "my.module"; className = "MyType"; localAttrName="myAttribute";
	 * resolveModelPart($moduleName + ":" + $className + "#" + $localAttrName);
	 * }</pre>
	 *
	 * <p>
	 * <b>Output:</b> <code>`my.module:MyType#myAttribute`</code>
	 * </p>
	 *
	 * <p>
	 * <b>Simple type resolution</b>
	 * </p>
	 *
	 * <pre>{
	 * moduleName = "my.module"; className = "MyType";
	 * resolveModelPart($moduleName + ":" + $className);
	 * }</pre>
	 *
	 * <p>
	 * <b>Output:</b> <code>`my.module:MyType`</code>
	 * </p>
	 *
	 * @param partName
	 *        The fully qualified name of the model element to be resolved. Type: String.
	 * @return The model element with the fully qualified name <code>partName</code>.
	 */
	@Label("Resolve model elements")
	@SideEffectFree
	@Unfiltered
	@ResultType("tl.model:TLModelPart")
	public static TLObject resolveModelPart(@Mandatory Object partName) {
		return TLModelUtil.resolveModelPart(asString(partName));
	}

	/**
	 * Returns the serialized name of the Java enum constant <code>enum</code>. The serialized name
	 * is the name used in configuration files (XML, JSON). For regular Java enums this is the Java
	 * constant name. For enums implementing <code>ExternallyNamed</code> or annotated with
	 * <code>@Name</code>, the serialized name may differ from the Java constant name.
	 *
	 * <p>
	 * <b>Get the serialized name of an enum constant</b>
	 * </p>
	 *
	 * <pre>enumName(resolveEnum("com.top_logic.basic.config.MapOperation", "add"))</pre>
	 *
	 * <p>
	 * <b>Output:</b> <code>"add"</code>
	 * </p>
	 *
	 * <p>
	 * The serialized name of the <code>MapOperation.ADD</code> constant.
	 * </p>
	 *
	 * @param value
	 *        The Java enum constant whose serialized name is to be determined. Type: Enum.
	 * @return The serialized name of the enum constant <code>enum</code>.
	 */
	@Label("Serialized name of an enum constant")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	public static String enumName(@Mandatory @Name("enum") Object value) {
		if (value == null) {
			return null;
		}
		if (!value.getClass().isEnum()) {
			throw new TopLogicException(ERROR_NOT_AN_ENUM__VALUE__EXPR.fill(value, argument(0)));
		}
		return ConfigUtil.getEnumExternalName((Enum<?>) value);
	}

	/**
	 * Resolves a Java enum constant by the fully qualified class name <code>type</code> of the enum
	 * and its serialized name <code>name</code>. The serialized name is the name used in
	 * configuration files (XML, JSON). This is the inverse operation of <code>enumName()</code>.
	 *
	 * <p>
	 * <b>Resolve an enum constant by name</b>
	 * </p>
	 *
	 * <pre>resolveEnum("com.top_logic.basic.config.MapOperation", "add")</pre>
	 *
	 * <p>
	 * <b>Output:</b> <code>MapOperation.ADD</code>
	 * </p>
	 *
	 * <p>
	 * Resolves the <code>MapOperation</code> enum constant with serialized name <code>"add"</code>.
	 * </p>
	 *
	 * <p>
	 * <b>Round-trip with <code>enumName()</code></b>
	 * </p>
	 *
	 * <pre>enumName(resolveEnum("com.top_logic.basic.config.MapOperation", "add"))</pre>
	 *
	 * <p>
	 * <b>Output:</b> <code>"add"</code>
	 * </p>
	 *
	 * @param type
	 *        The fully qualified Java class name of the enum type. Type: String.
	 * @param name
	 *        The serialized name of the enum constant to resolve. Type: String.
	 * @return The enum constant of type <code>type</code> with the serialized name <code>name</code>. Type:
	 *         Enum.
	 */
	@Label("Resolve enum constant by name")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@Unfiltered
	@ResultType(TypeSpec.STRING_TYPE)
	public static Object resolveEnum(@Mandatory Object type, @Mandatory Object name) {
		try {
			@SuppressWarnings("rawtypes")
			Class<? extends Enum> enumType = ConfigUtil.getClassForNameMandatory(Enum.class, "type", asString(type));
			return ConfigUtil.getEnum(enumType, asString(name));
		} catch (ConfigurationException ex) {
			throw new ConfigurationError(ex);
		}
	}

	/**
	 * Loads the specified attributes of a given set of objects from the database with an optimized
	 * bulk load and keeps the values in the cache until the given function has been evaluated.
	 *
	 * <p>
	 * <b>Explanation</b>
	 * </p>
	 *
	 * <p>
	 * If the value of an object is queried during a function evaluation, it is possible that the
	 * corresponding value has not yet been loaded from the database. In this case, the value is
	 * loaded on access. If an operation is executed on many objects, this can lead to a large number
	 * of database accesses, which slow down the evaluation. The preload operation can be used to
	 * ensure that the load operation is optimized on a large number of objects in advance so that
	 * the function evaluation can then take place quickly on the temporarily stored values.
	 * </p>
	 *
	 * @param objects
	 *        The objects whose attributes are to be loaded. Type: Set of objects.
	 * @param attributes
	 *        Attributes that are to be loaded on all given objects. Type: Set of attributes and references.
	 * @param fun
	 *        Function that is evaluated on the input set after the load operation.
	 * @return The value calculated by the given function is returned.
	 */
	@Label("Database preload operation")
	@Unfiltered
	@SideEffectFree(canEvaluateAtCompileTime = true)
	public static Object preload(@Mandatory Object objects, @Mandatory Object attributes,
			@Mandatory Function<Object, Object> fun) {
		Collection<?> input = asCollection(objects);
		Preloader preload = new Preloader();
		for (Object entry : asCollection(attributes)) {
			Object attribute = asSingleElement(argument(1), entry);
			if (attribute != null) {
				AttributePreload.preload(asTypePart(argument(1), attribute)).contribute(preload);
			}
		}
		try (AccessContext context = preload.prepare(input)) {
			return fun.apply(input);
		}
	}

}
