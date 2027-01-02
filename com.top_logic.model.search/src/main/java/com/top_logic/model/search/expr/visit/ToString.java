/*
 * SPDX-FileCopyrightText: 2013 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.visit;

import static com.top_logic.model.search.expr.SearchExpressionFactory.*;

import java.util.Arrays;
import java.util.Collection;
import java.util.List;

import com.top_logic.base.services.simpleajax.HTMLFragment;
import com.top_logic.layout.basic.fragments.RenderedFragment;
import com.top_logic.model.search.expr.Access;
import com.top_logic.model.search.expr.All;
import com.top_logic.model.search.expr.And;
import com.top_logic.model.search.expr.AnnotatedSearchExpression;
import com.top_logic.model.search.expr.ArithmeticExpr;
import com.top_logic.model.search.expr.AssociationNavigation;
import com.top_logic.model.search.expr.At;
import com.top_logic.model.search.expr.BinaryOperation;
import com.top_logic.model.search.expr.Block;
import com.top_logic.model.search.expr.Call;
import com.top_logic.model.search.expr.Compare;
import com.top_logic.model.search.expr.CompareOp;
import com.top_logic.model.search.expr.ContainsAll;
import com.top_logic.model.search.expr.ContainsElement;
import com.top_logic.model.search.expr.ContainsSome;
import com.top_logic.model.search.expr.Desc;
import com.top_logic.model.search.expr.Filter;
import com.top_logic.model.search.expr.Flatten;
import com.top_logic.model.search.expr.Foreach;
import com.top_logic.model.search.expr.FunctionCall;
import com.top_logic.model.search.expr.FunctionValue;
import com.top_logic.model.search.expr.GetDay;
import com.top_logic.model.search.expr.IfElse;
import com.top_logic.model.search.expr.InstanceOf;
import com.top_logic.model.search.expr.Intersection;
import com.top_logic.model.search.expr.IsEmpty;
import com.top_logic.model.search.expr.IsEqual;
import com.top_logic.model.search.expr.IsStringEqual;
import com.top_logic.model.search.expr.IsStringGreater;
import com.top_logic.model.search.expr.KBQuery;
import com.top_logic.model.search.expr.Lambda;
import com.top_logic.model.search.expr.Length;
import com.top_logic.model.search.expr.ListExpr;
import com.top_logic.model.search.expr.Literal;
import com.top_logic.model.search.expr.Not;
import com.top_logic.model.search.expr.Or;
import com.top_logic.model.search.expr.Recursion;
import com.top_logic.model.search.expr.Referers;
import com.top_logic.model.search.expr.Round;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.SingleElement;
import com.top_logic.model.search.expr.Singleton;
import com.top_logic.model.search.expr.Size;
import com.top_logic.model.search.expr.Sort;
import com.top_logic.model.search.expr.StringContains;
import com.top_logic.model.search.expr.StringEndsWith;
import com.top_logic.model.search.expr.StringOperation;
import com.top_logic.model.search.expr.StringStartsWith;
import com.top_logic.model.search.expr.Try;
import com.top_logic.model.search.expr.UnaryOperation;
import com.top_logic.model.search.expr.Union;
import com.top_logic.model.search.expr.Update;
import com.top_logic.model.search.expr.Var;
import com.top_logic.model.search.expr.config.ExprPrinter;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.search.expr.html.AttributeMacro;
import com.top_logic.model.search.expr.html.HtmlMacro;
import com.top_logic.model.search.expr.html.TagMacro;
import com.top_logic.model.util.TLModelUtil;

/**
 * Output of a {@link SearchExpression} as human-readable text.
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public final class ToString {

	private ToString() {
		// Static methods only.
	}

	/**
	 * Implementation of {@link Object#toString()} for a {@link SearchExpression}.
	 */
	public static String toString(SearchExpression expr) {
		StringBuilder out = new StringBuilder();
		try {
			append(out, expr);
		} catch (Exception ex) {
			// Without thread context, printing model part names fails.
			out.append("ERROR: ");
			out.append(ex.getClass().getName());
			out.append(": ");
			out.append(ex.getMessage());
		}
		return out.toString();
	}

	/**
	 * Appends the text of the given expression.
	 */
	public static void append(StringBuilder out, SearchExpression expr) {
		switch (expr) {
			case Lambda node -> {
				out.append("(");
				out.append(node.name());
				out.append(" -> ");
				append(out, node.body());
				out.append(")");
			}
			case Call node -> {
				SearchExpression function = node.function();
				if (function instanceof Lambda) {
					Lambda lambda = (Lambda) function;
					out.append("{");
					out.append(lambda.name());
					out.append(" = ");
					append(out, node.argument());
					out.append("; ");
					append(out, lambda.body());
					out.append("; ");
					out.append("}");
				} else {
					append(out, function);
					out.append("(");
					append(out, node.argument());
					out.append(")");
				}
			}
			case Recursion node -> {
				out.append(SearchBuilder.RECURSION_FUN);
				out.append("(");
				append(out, node.start());
				out.append(", ");
				append(out, node.function());
				out.append(", ");
				out.append(node.minDepth());
				out.append(", ");
				out.append(node.maxDepth());
				out.append(")");
			}
			case Var node -> {
				out.append('$');
				out.append(node.name());
			}
			case All node -> {
				out.append("all(");
				out.append(TLModelUtil.qualifiedName(node.instanceType()));
				out.append(")");
			}
			case KBQuery node -> {
				out.append("query(");
				out.append(node.query());
				out.append(" : ");
				out.append(node.getClassType());
				for (SearchExpression filter : node.filters()) {
					out.append(", filter: ");
					append(out, filter);
				}
				KBQuery unrestricted = node.unrestricted();
				if (unrestricted != null) {
					out.append(", unrestricted: ");
					append(out, unrestricted);
				}
				out.append(")");
			}
			case InstanceOf node -> {
				out.append('(');
				append(out, node.value());
				out.append(" instanceof ");
				out.append(TLModelUtil.qualifiedName(node.checkType()));
				out.append(')');
			}
			case Union node -> binaryOperation(out, "union", node);
			case Intersection node -> binaryOperation(out, "intersection", node);
			case Foreach node -> operation(out, node.skipReadDenied() ? "map" : "foreach", node.base(),
				node.function());
			case Flatten node -> unaryOperation(out, "flatten", node);
			case Singleton node -> unaryOperation(out, "singleton", node);
			case SingleElement node -> unaryOperation(out, "singleElement", node);
			case Filter node -> operation(out, "filter", node.base(), node.function());
			case FunctionCall node -> operation(out, node.getName(), node.arguments());
			case Access node -> {
				append(out, node.self());
				out.append(".");
				out.append(node.part().getName());
			}
			case At node -> {
				append(out, node.self());
				out.append("[");
				append(out, node.index());
				out.append("]");
			}
			case Update node -> {
				append(out, node.self());
				out.append(".update(");
				out.append("`");
				out.append(node.part());
				out.append("`");
				out.append(", ");
				append(out, node.value());
				out.append(")");
			}
			case Block node -> {
				out.append("{");
				for (SearchExpression content : node.contents()) {
					append(out, content);
					out.append("; ");
				}
				out.append("}");
			}
			case Referers node -> {
				append(out, node.target());
				out.append(".");
				out.append("referers(`");
				out.append(TLModelUtil.qualifiedName(node.reference()));
				out.append("`)");
			}
			case AssociationNavigation node -> {
				out.append(node.destinationEnd().getOwner().getName());
				out.append(".");
				out.append(node.destinationEnd().getName());
				out.append(" for ");
				out.append(node.sourceEnd().getOwner().getName());
				out.append(".");
				out.append(node.sourceEnd().getName());
				out.append(" = ");
				append(out, node.source());
			}
			case Literal node -> {
				Object value = node.value();
				if (value instanceof String) {
					out.append('"');
					out.append(value);
					out.append('"');
				} else if (value instanceof Collection<?> && ((Collection<?>) value).isEmpty()) {
					out.append("none()");
				} else if (value instanceof RenderedFragment text) {
					out.append(ExprPrinter.quoteHtml(text.getRenderedContent()));
				} else {
					out.append(value);
				}
			}
			case IsEmpty node -> unaryOperation(out, "isEmpty", node);
			case Not node -> unaryOperation(out, "not", node);
			case ArithmeticExpr node -> operation(out, node.op().name().toLowerCase(), node.left(), node.right());
			case And node -> binaryOperation(out, "and", node);
			case Or node -> binaryOperation(out, "or", node);
			case IfElse node -> {
				out.append('(');
				append(out, node.condition());
				out.append(" ? ");
				append(out, node.ifClause());
				out.append(" : ");
				append(out, node.elseClause());
				out.append(')');
			}
			case IsEqual node -> binaryOperation(out, "isEqual", node);
			case Compare node -> operation(out, "compare", node.left(), node.right());
			case CompareOp node -> {
				append(out, node.left());
				out.append(" ");
				out.append(node.kind().getOperator());
				out.append(" ");
				append(out, node.right());
			}
			case Round node -> operation(out, "round", node.left(), node.right());
			case GetDay node -> operation(out, "day", node.argument());
			case IsStringEqual node -> stringOperation(out, "isStringEqual", node);
			case IsStringGreater node -> stringOperation(out, "isStringGreater", node);
			case StringContains node -> stringOperation(out, "stringContains", node);
			case StringStartsWith node -> stringOperation(out, "stringStartsWith", node);
			case StringEndsWith node -> stringOperation(out, "stringEndsWith", node);
			case Desc node -> operation(out, "desc", node.argument());
			case Length node -> operation(out, "length", node.argument());
			case Size node -> operation(out, "size", node.argument());
			case ListExpr node -> operation(out, "list", node.elements());
			case Sort node -> operation(out, "sort", node.list(), node.comparator());
			case ContainsElement node -> binaryOperation(out, "containsElement", node);
			case ContainsAll node -> binaryOperation(out, "containsAll", node);
			case ContainsSome node -> binaryOperation(out, "containsSome", node);
			case HtmlMacro node -> {
				out.append("{{{");
				for (SearchExpression content : node.contents()) {
					if (isHtmlNative(content)) {
						append(out, content);
					} else {
						appendEmbedded(out, content);
					}
				}
				out.append("}}}");
			}
			case TagMacro node -> {
				out.append('<');
				out.append(node.tag());
				for (SearchExpression attr : node.attributes()) {
					append(out, attr);
				}
				if (node.empty()) {
					out.append("/>");
				} else {
					out.append('>');
				}
			}
			case AttributeMacro node -> {
				out.append(' ');
				out.append(node.name());
				out.append('=');
				out.append('"');
				if (node.value() instanceof HtmlMacro values) {
					for (SearchExpression content : values.contents()) {
						appendAttributeContent(out, content);
					}
				} else {
					appendAttributeContent(out, node.value());
				}
				out.append('"');
			}
			case Try node -> {
				out.append("try(");
				append(out, node.tryBlock());
				if (node.catchBlock() != null) {
					out.append(", ");
					append(out, node.catchBlock());
				}
				out.append(")");
			}
			case FunctionValue node -> append(out, node.getFunction());
			case AnnotatedSearchExpression node -> append(out, node.getExecutable());
			default -> operation(out, expr.getClass().getSimpleName(), expr.parts());
		}
	}

	private static void appendAttributeContent(StringBuilder out, SearchExpression content) {
		if (content instanceof Literal(RenderedFragment text)) {
			out.append(ExprPrinter.quoteAttribute(text.getRenderedContent()));
		} else {
			appendEmbedded(out, content);
		}
	}

	/**
	 * Appends an expression embedded into HTML, e.g. a variable reference: it must be wrapped in "{...}"
	 * to be distinguishable from literal HTML content.
	 */
	private static void appendEmbedded(StringBuilder out, SearchExpression expr) {
		out.append('{');
		append(out, expr);
		out.append('}');
	}

	/**
	 * Whether the given {@link HtmlMacro} content is literal HTML (a tag, a piece of text, or an
	 * end tag) as opposed to an embedded expression.
	 */
	private static boolean isHtmlNative(SearchExpression content) {
		if (content instanceof TagMacro) {
			return true;
		}
		if (content instanceof Literal) {
			// Literal HTML text and end tags are compiled to a literal HTMLFragment, see
			// SearchExpressions.text(String) and SearchExpressions.endTag(String).
			return ((Literal) content).value() instanceof HTMLFragment;
		}
		return false;
	}

	private static void unaryOperation(StringBuilder out, String name, UnaryOperation expr) {
		operation(out, name, expr.argument());
	}

	private static void binaryOperation(StringBuilder out, String name, BinaryOperation expr) {
		operation(out, name, expr.left(), expr.right());
	}

	private static void stringOperation(StringBuilder out, String name, StringOperation expr) {
		operation(out, name, expr.left(), expr.right(), literal(expr.caseSensitive()));
	}

	private static void operation(StringBuilder out, String name, SearchExpression... args) {
		operation(out, name, Arrays.asList(args));
	}

	private static void operation(StringBuilder out, String name, List<SearchExpression> args) {
		out.append(name);
		out.append("(");
		boolean first = true;
		for (SearchExpression expr : args) {
			if (first) {
				first = false;
			} else {
				out.append(", ");
			}
			append(out, expr);
		}
		out.append(")");
	}

}
