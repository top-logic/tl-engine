/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations;

import static com.top_logic.model.search.expr.SearchExpression.*;

import java.util.function.Function;

import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.element.meta.TypeSpec;
import com.top_logic.model.search.expr.CompareKind;
import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.SearchExpressionFactory;
import com.top_logic.model.search.expr.query.Args;

/**
 * TL-Script functions comparing values and controlling the evaluation.
 */
@ScriptPrefix("")
public class LogicFunctions extends TLScriptFunctions {

	/**
	 * Returns the result of the evaluation of <code>then</code> or <code>else</code> depending on
	 * the evaluation of <code>test</code>. If the evaluation of <code>test</code> is
	 * <code>true</code>, then <code>then</code> is evaluated and the result is returned, otherwise
	 * <code>else</code>.
	 *
	 * <p>
	 * All of the above notations are equivalent. Alternative notation: {@link #ifElse}.
	 * </p>
	 *
	 * <p>
	 * For case distinctions where multiple conditions must be evaluated, there is the alternative
	 * <a class="tlObject" href="?page=switch">switch</a> syntax. This avoids the nesting of conditions and leads to a
	 * much better
	 * readability in this case.
	 * </p>
	 *
	 * <p>
	 * <b>Notation with "if</b>
	 * </p>
	 *
	 * <pre>{
	 *   time = dateTime(2021, 9, 13, 15, 24);
	 *   hour = $time.toSystemCalendar().hour();
	 *   ($hour &gt; 12).if("Nachmittag", "Vormittag")
	 * }</pre>
	 *
	 * <p>
	 * <b>Output:</b> Nachmittag
	 * </p>
	 *
	 * <p>
	 * The hour 13 is greater than 12, therefore the expression of "then" is output (note the time
	 * zone!).
	 * </p>
	 *
	 * <p>
	 * <b>Shortened notation</b>
	 * </p>
	 *
	 * <pre>{
	 *   x = 16;
	 *   ($x &gt;= 18)? "Here is your alcohol": "No alcohol vor kids!";
	 * }</pre>
	 *
	 * <p>
	 * <b>Output:</b> No alcohol for kids!
	 * </p>
	 *
	 * <p>
	 * Since x is less than 18, the result of <code>else</code> is returned.
	 * </p>
	 *
	 * <p>
	 * <b>Chained conditions</b>
	 * </p>
	 *
	 * <p>
	 * A shortened notation in the <code>else</code> part needs no parentheses: <code>a ? b : c ? d :
	 * e</code> means <code>a ? b : (c ? d : e)</code>. The same holds for the <code>then</code>
	 * part: <code>a ? b ? c : d : e</code> means <code>a ? (b ? c : d) : e</code>.
	 * </p>
	 *
	 * <pre>{
	 *   x = 16;
	 *   $x &gt; 100 ? "large" : $x &gt; 10 ? "medium" : "small";
	 * }</pre>
	 *
	 * <p>
	 * <b>Output:</b> medium
	 * </p>
	 *
	 * <p>
	 * Since x is not greater than 100, the condition in the <code>else</code> part decides.
	 * </p>
	 *
	 * @param test
	 *        An expression that returns <code>true</code> or <code>false</code> after evaluation.
	 * @param then
	 *        An expression that evaluates when <code>test</code> returns <code>true </code>.
	 * @param otherwise
	 *        An expression that evaluates if <code>test</code> results in <code>false</code>.
	 * @return The result of evaluating <code>then</code> or <code>else</code>, depending on the result of
	 *         <code>test</code>.
	 */
	@Name("if")
	public static SearchExpression ifThenElse(@Mandatory SearchExpression test, @Mandatory SearchExpression then,
			@Name("else") SearchExpression otherwise) {
		return SearchExpressionFactory.ifElse(test, then, otherwise);
	}

	/**
	 * Returns the result of the evaluation of <code>then</code> or <code>else</code> depending on
	 * the evaluation of <code>test</code>. If the evaluation of <code>test</code> is
	 * <code>true</code>, then <code>then</code> is evaluated and the result is returned, otherwise
	 * <code>else</code>.
	 *
	 * <p>
	 * Alternative notation for <code>if($text, $then, $else)</code>, which sometimes fits more
	 * legibly into an evaluation chain, see {@link #ifThenElse if}.
	 * </p>
	 *
	 * <p>
	 * For case distinctions where multiple conditions must be evaluated, there is the alternative
	 * <a class="tlObject" href="?page=switch">switch</a> syntax. This avoids the nesting of conditions and leads to a
	 * much better
	 * readability in this case.
	 * </p>
	 *
	 * <pre>{
	 *   x = 55;
	 *   ($x % 10 == 0).ifElse($x / 10, $x * 2)
	 * }</pre>
	 *
	 * <p>
	 * <b>Output:</b> 110
	 * </p>
	 *
	 * <p>
	 * If x is divisible by 10, the result of x/10 is returned. Otherwise the result of x*2
	 * </p>
	 *
	 * @param test
	 *        An expression that returns <code>true</code> or <code>false</code> after evaluation.
	 * @param then
	 *        An expression that evaluates when <code>test</code> returns <code>true </code>.
	 * @param otherwise
	 *        An expression that evaluates if <code>test</code> results in <code>false</code>.
	 * @return The result of evaluating <code>then</code> or <code>else</code>, depending on the result of
	 *         <code>test</code>.
	 */
	public static SearchExpression ifElse(@Mandatory SearchExpression test, @Mandatory SearchExpression then,
			@Name("else") SearchExpression otherwise) {
		return SearchExpressionFactory.ifElse(test, then, otherwise);
	}

	/**
	 * Executes a try block and handles any errors that occur using a catch function. The try
	 * function implements a try-catch behavior for TL-Script that enables robust error handling.
	 *
	 * <p>
	 * The function works with two parameters:
	 * </p>
	 *
	 * <ol>
	 * <li><b>Try block</b>: The code block or expression to be executed that could cause an
	 * error</li>
	 * <li><b>Catch function</b>: The fallback function that is executed in the event of an
	 * error</li>
	 * </ol>
	 *
	 * <p>
	 * If the try block is executed successfully, its result is returned. If an error occurs, the
	 * catch function is executed. It always receives two arguments: the error <code>message</code>
	 * and the <code>value</code>.
	 * </p>
	 *
	 * <ul>
	 * <li><b>message</b>: The message of the error as <code>ResKey</code>, so that it is displayed
	 * in the language of the user. This applies to the error raised by <code>throw()</code> (also
	 * when <code>throw()</code> was given a plain text) as well as to errors of functions, which are
	 * always reported with a message key. To process the message as a string, convert it with
	 * <code>localize()</code>, e.g. <code>$message.localize()</code>.</li>
	 * <li><b>value</b>: The value passed as the third argument of <code>throw()</code>.
	 * <code>null</code> if the error did not originate from a <code>throw()</code> or
	 * <code>throw()</code> was called without a value.</li>
	 * </ul>
	 *
	 * <p>
	 * <code>try</code> also catches the abort of a secured evaluation that reads an attribute the
	 * current user may not read, see {@link ModelFunctions#get Missing read permission}.
	 * </p>
	 *
	 * <pre>try(
	 *   sendMail(
	 *     subject: $subject,
	 *     to: $emailAddr,
	 *     body: $emailBody
	 *   ),
	 *   catch: mailError -&gt; {
	 *     info("E-Mail-Zustellung an " + $emailAddr + " fehlgeschlagen. Grund: " + $mailError);
	 *     false
	 *   }
	 * )</pre>
	 *
	 * <p>
	 * <b>Output: </b>Attempts to send an e-mail. If successful, the result of <code>sendMail</code>
	 * is returned. If an error occurs, <code>false</code> is returned and a user info with the
	 * attempted e-mail address.
	 * </p>
	 *
	 * @param eval
	 *        The code block or expression that is to be executed. Type: Code block / expression.
	 * @param recovery
	 *        The fallback function that is executed when an error occurs. Receives two arguments: the error
	 *        message and the value passed via <code>throw()</code> (<code>value</code>). Type: Function.
	 * @return Returns the result of the try block if it was executed successfully. If an error occurs, the
	 *         result of the catch function is returned. If no catch function is specified,<code>null</code>
	 *         is returned in the event of an error.
	 */
	@Label("Try-Catch")
	@Name("try")
	public static SearchExpression tryExpr(@Mandatory SearchExpression eval,
			@Name("catch") SearchExpression recovery) {
		return SearchExpressionFactory.tryExpr(eval, recovery);
	}

	/**
	 * Evaluates the <code>fun</code> function and passes the result of the evaluations of the
	 * <code>a1, ..., an</code> expressions as arguments.
	 *
	 * <p>
	 * The syntax with the explicit <code>apply(...)</code> may only be used for <a class="tlObject"
	 * href="?page=Functions">user-defined functions</a> defined in the same script. Expressions like <code>date.apply(2015, 8,
	 * 6)</code> are not possible.
	 * </p>
	 *
	 * <p>
	 * When using a function, the function can be called on the first argument or the first argument
	 * is written with in the brackets:
	 * </p>
	 *
	 * <pre>3.14.round(1)</pre>
	 *
	 * <p>
	 * is equivalent to
	 * </p>
	 *
	 * <pre>round(3.14, 1)</pre>
	 *
	 * <p>
	 * <b>Function with one parameter</b>
	 * </p>
	 *
	 * <pre>{
	 *    myFunc = x -&gt; 5 * $x;
	 *    $myFunc.apply(8);
	 * }</pre>
	 *
	 * <p>
	 * <b>Output: </b>40
	 * </p>
	 *
	 * <p>
	 * The function receives the number 8 as parameter and multiplies it by 5.
	 * </p>
	 *
	 * <p>
	 * <b>Function with two parameters</b>
	 * </p>
	 *
	 * <pre>{
	 *    myFunc = x -&gt; y -&gt; $x * $y;
	 *    $myFunc.apply(8, 2);
	 * }</pre>
	 *
	 * <p>
	 * <b>Output: </b>16
	 * </p>
	 *
	 * <p>
	 * Multiplies the two parameters 8 and 2 with each other.
	 * </p>
	 *
	 * <p>
	 * <b>Direct function application without function variable (apply)</b>
	 * </p>
	 *
	 * <pre>(x -&gt; y -&gt; $x * $y).apply(8,3)</pre>
	 *
	 * <p>
	 * <b>Output: </b>24
	 * </p>
	 *
	 * <p>
	 * Functions do not have to be stored in a variable to be called. Apply can also be called
	 * directly.
	 * </p>
	 *
	 * <p>
	 * <b>Direct function application without function variable</b>
	 * </p>
	 *
	 * <pre>(x -&gt; y -&gt; $x * $y)(8,3)</pre>
	 *
	 * <p>
	 * <b>Output: </b>24
	 * </p>
	 *
	 * @param fun
	 *        A function to be executed. Type: Function.
	 * @param a
	 *        One or more parameters to pass to the function. Type: number/string/boolean/object/collection.
	 * @param more
	 *        Further parameters to pass to the function.
	 * @return The result of the function.
	 */
	@Label("Function application")
	public static SearchExpression apply(@Mandatory SearchExpression fun, @Mandatory SearchExpression a,
			SearchExpression... more) {
		return SearchExpressionFactory.call(SearchExpressionFactory.call(fun, a), more);
	}

	/**
	 * Applies the function <code>func</code> to the entire input value <code>input</code> and
	 * returns the result of this function. Unlike {@link CollectionFunctions#map map()} or
	 * {@link CollectionFunctions#foreach foreach()},
	 * which apply a function to each element of a set, <code>with()</code> applies the function to
	 * the complete result of the previous expression in the chain.
	 *
	 * <p>
	 * This makes it possible to use the result of a complex expression multiple times without having
	 * to break the chain or convert the expression into a block. The function <code>func</code>
	 * receives the entire result as an argument and can access it as required.
	 * </p>
	 *
	 * <p>
	 * <b>Calculation of statistics on a list</b>
	 * </p>
	 *
	 * <pre>list(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 15, 20, 25, 30)
	 *   .filter(x -&gt; $x &gt; 5)
	 *   .with(largeNumbers -&gt; {
	 *     "count": $largeNumbers.size(),
	 *     "sum": $largeNumbers.sum(),
	 *     "average": $largeNumbers.sum() / $largeNumbers.size(),
	 *     "min": $largeNumbers.min(),
	 *     "max": $largeNumbers.max(),
	 *     "doubled": $largeNumbers.map(x -&gt; $x * 2)
	 *   })</pre>
	 *
	 * <p>
	 * <b>Output: </b>An object with the calculated statistics: <code>{count=9.0, sum=130.0,
	 * average=14.444444444444445, min=6.0, max=30.0, doubled=[12.0, 14.0, 16.0, 18.0, 20.0, 30.0,
	 * 40.0, 50.0, 60.0]}</code>.
	 * </p>
	 *
	 * <p>
	 * <b>Conditional processing</b>
	 * </p>
	 *
	 * <pre>$data
	 *   .filter(item -&gt; $item.equals("active"))
	 *   .with(activeItems -&gt;
	 *       if($activeItems.size() &gt; 0,
	 *           {"status": "success", "data": $activeItems},
	 *           {"status": "empty", "message": "Keine aktiven Einträge gefunden"}
	 *       )
	 *   )</pre>
	 *
	 * <p>
	 * <b>Output: </b>Depending on the result, either a success object with the active entries or a
	 * message object if no active entries were found.
	 * </p>
	 *
	 * <p>
	 * <b>Transformation with reference to the original</b>
	 * </p>
	 *
	 * <pre>$customers
	 *   .filter(c -&gt; $c["orders"].size() &gt; 5)
	 *   .with(topCustomers -&gt; {
	 *       "customers": $topCustomers,
	 *       "summary": "Top-Kunden: " + $topCustomers.size() + " Kunden mit mehr als 5 Bestellungen",
	 *       "averageOrders": $topCustomers.map(c -&gt; $c["orders"].size()).sum() / $topCustomers.size()
	 *   })</pre>
	 *
	 * <p>
	 * <b>Output: </b>An object containing both the filtered customer list and a summary and
	 * calculated average values based on these customers.
	 * </p>
	 *
	 * @param input
	 *        The input value that is passed in full to the function. This is typically the result of the
	 *        previous expression in a method chain.
	 * @param func
	 *        The function that is to be applied to the entire input value. This function receives a
	 *        parameter (the input value) and can use it multiple times.
	 * @return The result of the evaluation of the function <code>func</code>. The return type depends on
	 *         what the <code>func</code> function returns.
	 */
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@Unfiltered
	@ResultType(TypeSpec.OBJECT_TYPE)
	public static Object with(@Mandatory Object input, @Mandatory Function<Object, Object> func) {
		return func.apply(input);
	}

	/**
	 * Boolean expression that evaluates to true if <code>e1</code> and <code>e2</code> evaluate to
	 * the same value.
	 *
	 * <p>
	 * Texts are equal only if they match character by character: <code>"a" == "A"</code> is
	 * <code>false</code>. The result does not depend on the language of the user.
	 * </p>
	 *
	 * <p>
	 * <b>See also</b>
	 * </p>
	 *
	 * <ul>
	 * <li>{@link DateFunctions#isDateEqual Equality on daily values}</li>
	 * <li>{@link NumberFunctions#isFloatEqual Equality on floating point numbers}</li>
	 * <li>{@link StringFunctions#isStringEqual Equality on strings}</li>
	 * </ul>
	 *
	 * <p>
	 * <b>Numbers</b>
	 * </p>
	 *
	 * <pre>1 == 1</pre>
	 *
	 * <p>
	 * <b>Output: </b> <code>true</code>
	 * </p>
	 *
	 * <p>
	 * <b>Equal quantities</b>
	 * </p>
	 *
	 * <pre>list(1, 2).equals(list(1, 2))</pre>
	 *
	 * <p>
	 * <b>Output: </b> <code>true</code>
	 * </p>
	 *
	 * <p>
	 * <b>Unequal quantities</b>
	 * </p>
	 *
	 * <pre>list(1, 2).equals(list("one", "two"))</pre>
	 *
	 * <p>
	 * <b>Output: </b><code>false</code>
	 * </p>
	 *
	 * @param e1
	 *        Object to be compared with <code>e2</code>. Type: Number/string/boolean/Business object/set.
	 * @param e2
	 *        Object to be compared with <code>e1</code>. Type: Number/string/boolean/Business object/set.
	 * @return <code>true</code>, if the result of the evaluation says that the two objects are identical.
	 */
	@Label("Test for equality")
	public static SearchExpression equals(@Mandatory SearchExpression e1, @Mandatory SearchExpression e2) {
		return SearchExpressionFactory.isEqual(e1, e2);
	}

	/**
	 * Boolean expression which evaluates to true if <code>e1</code> and <code>e2</code> evaluate to
	 * the same value.
	 *
	 * <p>
	 * <b>Deprecated</b>
	 * </p>
	 *
	 * <p>
	 * <em>Instead of <code>isEqual</code> <code>equals()</code> should be used.</em>
	 * </p>
	 *
	 * @param e1
	 *        The first value to compare.
	 * @param e2
	 *        The second value to compare.
	 * @return <code>true</code> if both values are equal, <code>false</code> otherwise.
	 */
	@Label("Test for equality (deprecated)")
	public static SearchExpression isEqual(@Mandatory SearchExpression e1, @Mandatory SearchExpression e2) {
		return SearchExpressionFactory.isEqual(e1, e2);
	}

	/**
	 * Boolean expression that evaluates to <code>true</code> if the result of evaluating
	 * <code>e1</code> is greater than the result of evaluating <code>e2</code>. See
	 * {@link #gt Greater than} for alternative functions.
	 *
	 * <p>
	 * <b>Numbers</b>
	 * </p>
	 *
	 * <pre>2.isGreater(1)</pre>
	 *
	 * <p>
	 * <b>Output: </b><code>true</code>
	 * </p>
	 *
	 * <p>
	 * <b>Unequal sets</b>
	 * </p>
	 *
	 * <pre>list(1, 2, 4).isGreater(list(1, 2, 3))</pre>
	 *
	 * <p>
	 * <b>Output: </b><code>true</code>
	 * </p>
	 *
	 * <p>
	 * Since sets are compared element by element, the first set is greater than the second because
	 * the number 4 is greater than the number 3 (see <a class="tlObject" href="?page=Comparisons">Comparison operators</a>).
	 * </p>
	 *
	 * <p>
	 * <b>Equal sets</b>
	 * </p>
	 *
	 * <pre>list(1, 2, 3).isGreater(list(1, 2, 3))</pre>
	 *
	 * <p>
	 * <b>Output: </b>false
	 * </p>
	 *
	 * <p>
	 * The sets are equal in size.
	 * </p>
	 *
	 * @param e1
	 *        Object to be compared with <code>e2</code>. Type: Number/string/set.
	 * @param e2
	 *        Object to be compared with <code>e1</code>. Type: Number/string/set.
	 * @return <code>true</code>, if the result of the evaluation says that <code>e1</code> is greater than
	 *         <code>e2</code>.
	 */
	public static SearchExpression isGreater(@Mandatory SearchExpression e1, @Mandatory SearchExpression e2) {
		return SearchExpressionFactory.compareOp(CompareKind.GT, e1, e2);
	}

	/**
	 * Boolean expression that evaluates to <code>true</code> if the result of evaluating
	 * <code>e1</code> is greater than the result of evaluating <code>e2</code>. See
	 * {@link #isGreater} for alternative functions.
	 *
	 * <p>
	 * Texts are compared by their character codes, so that the result does not depend on the
	 * language of the user, see <a class="tlObject" href="?page=Comparisons">comparison operators</a>.
	 * </p>
	 *
	 * <p>
	 * <b>Numbers</b>
	 * </p>
	 *
	 * <pre>2 &gt; 1</pre>
	 *
	 * <p>
	 * <b>Output: </b><code>true</code>
	 * </p>
	 *
	 * <p>
	 * <b>Unequal sets</b>
	 * </p>
	 *
	 * <pre>list(1, 2, 4).gt(list(1, 2, 3))</pre>
	 *
	 * <p>
	 * <b>Output: </b><code>true</code>
	 * </p>
	 *
	 * <p>
	 * Since sets are compared element by element, the first set is greater than the second because
	 * the number 4 is greater than the number 3 (see <a class="tlObject" href="?page=Comparisons">Comparison operators</a>).
	 * </p>
	 *
	 * <p>
	 * <b>Equal sets</b>
	 * </p>
	 *
	 * <pre>list(1, 2, 3).gt(list(1, 2, 3))</pre>
	 *
	 * <p>
	 * <b>Output: </b><code>false</code>
	 * </p>
	 *
	 * <p>
	 * The sets are equal in size.
	 * </p>
	 *
	 * @param e1
	 *        Object to be compared with <code>e2</code>. Type: Number/string/set.
	 * @param e2
	 *        Object to be compared with <code>e1</code>. Type: Number/string/set.
	 * @return <code>true</code>, if the result of the evaluation says that <code>e1</code> is greater than
	 *         <code>e2</code>.
	 */
	@Label("Greater than")
	public static SearchExpression gt(@Mandatory SearchExpression e1, @Mandatory SearchExpression e2) {
		return SearchExpressionFactory.compareOp(CompareKind.GT, e1, e2);
	}

	/**
	 * Boolean expression that evaluates to <code>true</code> if the result of evaluating
	 * <code>e1</code> is greater than or equal to the result of evaluating <code>e2</code>.
	 *
	 * <p>
	 * Texts are compared by their character codes, so that the result does not depend on the
	 * language of the user, see <a class="tlObject" href="?page=Comparisons">comparison operators</a>.
	 * </p>
	 *
	 * <p>
	 * <b>Numbers</b>
	 * </p>
	 *
	 * <pre>1 &gt;= 1</pre>
	 *
	 * <p>
	 * <b>Output: </b><code>true</code>
	 * </p>
	 *
	 * <p>
	 * <b>Unequal sets</b>
	 * </p>
	 *
	 * <pre>list(1, 2, 4).ge(list(1, 2, 3))</pre>
	 *
	 * <p>
	 * <b>Output: </b><code>true</code>
	 * </p>
	 *
	 * <p>
	 * Since sets are compared element by element, the first set is greater than the second because
	 * the number 4 is greater than the number 3 (see <a class="tlObject" href="?page=Comparisons">Comparison operators</a>).
	 * </p>
	 *
	 * <p>
	 * <b>Equal sets</b>
	 * </p>
	 *
	 * <pre>list(1, 2, 3).ge(list(1, 2, 3))</pre>
	 *
	 * <p>
	 * <b>Output: </b><code>true</code>
	 * </p>
	 *
	 * @param e1
	 *        Object to be compared with <code>e2</code>. Type: Number/string/set.
	 * @param e2
	 *        Object to be compared with <code>e1</code>. Type: Number/string/set.
	 * @return <code>true</code>, if the result of the evaluation says that <code>e1</code> is greater than
	 *         or equal to <code>e2</code>.
	 */
	@Label("Greater or equal")
	public static SearchExpression ge(@Mandatory SearchExpression e1, @Mandatory SearchExpression e2) {
		return SearchExpressionFactory.compareOp(CompareKind.GE, e1, e2);
	}

	/**
	 * Indicates whether the result of <code>e1</code> is less than that of <code>e2</code>.
	 *
	 * <p>
	 * Texts are compared by their character codes, so that the result does not depend on the
	 * language of the user, see <a class="tlObject" href="?page=Comparisons">comparison operators</a>.
	 * </p>
	 *
	 * <p>
	 * <b>Numbers</b>
	 * </p>
	 *
	 * <pre>1 &lt; 2</pre>
	 *
	 * <p>
	 * <b>Output: </b>true
	 * </p>
	 *
	 * <p>
	 * <b>Sets</b>
	 * </p>
	 *
	 * <pre>list(1, 2, 3).lt(list(1, 2, 4))</pre>
	 *
	 * <p>
	 * <b>Output: </b><code>true</code>
	 * </p>
	 *
	 * <p>
	 * Since sets are compared element by element, the first set is smaller than the second because
	 * the number 3 is smaller than the number 4 (see <a class="tlObject" href="?page=Comparisons">comparison operators</a>).
	 * </p>
	 *
	 * <p>
	 * <b>Equal sets</b>
	 * </p>
	 *
	 * <pre>list(1, 2, 3).lt(list(1, 2, 3))</pre>
	 *
	 * <p>
	 * <b>Output: </b><code>false</code>
	 * </p>
	 *
	 * <p>
	 * The sets are the same size.
	 * </p>
	 *
	 * @param e1
	 *        Object to be compared with <code>e2</code>. Type: Number/string/set.
	 * @param e2
	 *        Object to be compared with <code>e1</code>. Type: Number/string/set.
	 * @return <code>true</code>, if the result of the evaluation says that <code>e1</code> is smaller than
	 *         <code>e2</code>.
	 */
	@Label("Smaller than")
	public static SearchExpression lt(@Mandatory SearchExpression e1, @Mandatory SearchExpression e2) {
		return SearchExpressionFactory.compareOp(CompareKind.LT, e1, e2);
	}

	/**
	 * Boolean expression that evaluates to <code>true</code> if the result of evaluating
	 * <code>e1</code> is less than or equal to the result of evaluating <code>e2</code>.
	 *
	 * <p>
	 * Texts are compared by their character codes, so that the result does not depend on the
	 * language of the user, see <a class="tlObject" href="?page=Comparisons">comparison operators</a>.
	 * </p>
	 *
	 * <p>
	 * <b>Numbers</b>
	 * </p>
	 *
	 * <pre>1 &lt;= 1</pre>
	 *
	 * <p>
	 * <b>Output: </b>true
	 * </p>
	 *
	 * <p>
	 * <b>Unequal sets</b>
	 * </p>
	 *
	 * <pre>list(1, 2, 3).le(list(1, 2, 4))</pre>
	 *
	 * <p>
	 * <b>Output: </b><code>true</code>
	 * </p>
	 *
	 * <p>
	 * Since sets are compared element by element, the first set is smaller than the second because
	 * the number 3 is smaller than the number 4 (see <a class="tlObject" href="?page=Comparisons">comparison operators</a>).
	 * </p>
	 *
	 * <p>
	 * <b>Equal sets</b>
	 * </p>
	 *
	 * <pre>list(1, 2, 3).le(list(1, 2, 3))</pre>
	 *
	 * <p>
	 * <b>Output: </b><code>true</code>
	 * </p>
	 *
	 * @param e1
	 *        Object to be compared with <code>e2</code>. Type: Number/string/set.
	 * @param e2
	 *        Object to be compared with <code>e1</code>. Type: Number/string/set.
	 * @return <code>true</code>, if the result of the evaluation says that <code>e1</code> is less than or
	 *         equal to <code>e2</code>.
	 */
	@Label("Smaller or equal")
	public static SearchExpression le(@Mandatory SearchExpression e1, @Mandatory SearchExpression e2) {
		return SearchExpressionFactory.compareOp(CompareKind.LE, e1, e2);
	}

	/**
	 * Converts a value to a boolean. This conversion usually happens automatically when a value is
	 * used in a context where a boolean is expected, e.g. in a <a class="tlObject" href="?page=Conditions">condition</a> like
	 * <code>$value.ifElse(true, false)</code>. The explicit conversion may be necessary if a boolean
	 * value is to be stored in an attribute of a model element.
	 *
	 * <p>
	 * The result is calculated as follows:
	 * </p>
	 *
	 * <ul>
	 * <li><code>false</code>, if <code>value</code> is <code>false</code>, <code>null</code>, or
	 * empty,</li>
	 * <li><code>true</code> for all other cases</li>
	 * </ul>
	 *
	 * <p>
	 * <b>Boolean value</b>
	 * </p>
	 *
	 * <pre>false.toBoolean()</pre>
	 *
	 * <p>
	 * <b>Output:</b> <code>false</code>
	 * </p>
	 *
	 * <p>
	 * <b>Non-boolean value</b>
	 * </p>
	 *
	 * <pre>date(2021, 5, 8).toBoolean()</pre>
	 *
	 * <p>
	 * <b>Output:</b> <code>true</code>
	 * </p>
	 *
	 * <p>
	 * Since the date value is neither null, empty, nor false, this results in true.
	 * </p>
	 *
	 * <p>
	 * <b>Null</b>
	 * </p>
	 *
	 * <pre>null.toBoolean()</pre>
	 *
	 * <p>
	 * <b>Output:</b> <code>false</code>
	 * </p>
	 *
	 * <p>
	 * <b>Empty list</b>
	 * </p>
	 *
	 * <pre>list().toBoolean()</pre>
	 *
	 * <p>
	 * <b>Output:</b> <code>false</code>
	 * </p>
	 *
	 * <p>
	 * Since the list is empty, this results in <code>false</code>.
	 * </p>
	 *
	 * @param value
	 *        A value to be converted to a boolean. Type: Number/string/boolean/Business object/set.
	 * @return The converted value.
	 */
	@Label("Convert to truth value")
	@SideEffectFree
	@CallDependent(Condition.class)
	public static boolean toBoolean(@Mandatory Object value) {
		return asBoolean(value);
	}

	/**
	 * {@link CallProperties} of {@link LogicFunctions#toBoolean(Object)}: The database decides whether a
	 * query has a result, if possible.
	 */
	public static final class Condition implements CallProperties {
		@Override
		public boolean canEvaluateAtCompileTime(Object[] arguments) {
			return true;
		}

		@Override
		public Computed compute(SearchExpression[] arguments, EvalContext definitions) {
			return new Computed(Boolean.valueOf(evalCondition(arguments[0], definitions, Args.none())));
		}
	}

}
