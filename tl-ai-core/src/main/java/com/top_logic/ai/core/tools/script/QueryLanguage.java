/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.script;

/**
 * What a model is told about the application's query language (TL-Script): the rules of the language
 * and a cheat sheet of its functions.
 *
 * <p>
 * No model has seen the language in training, and what it guesses of it is mostly wrong in the same
 * few places: a variable without <code>$</code>, a dictionary read like an object, months counted
 * from one, a date that is no calendar, {@code sort} taking a comparator. The texts say those once,
 * where a model reads them:
 * </p>
 * <ul>
 * <li>{@link #READING} is appended to the answer of {@code query} or {@code present} whose query
 * fails - on demand, because a sheet in the tool's description would be paid for in every request, and
 * most questions need none of it; once per run, see {@link ReadingHelp}.</li>
 * <li>{@link #CHEAT_SHEET}, reading and writing, stands in a skill or a system prompt in place of
 * {@link #CHEAT_SHEET_PLACEHOLDER} - in the skill that teaches {@code changeData}, which a model loads
 * before it writes a change.</li>
 * <li>{@link #RULES}, the language without its functions, is part of both. A text that does not need
 * the whole sheet gets the rules in place of {@link #RULES_PLACEHOLDER}.</li>
 * </ul>
 *
 * <p>
 * A model reads these texts with every use, so a line states one fact and shows it. An example stands
 * between two double backquotes, an example of a mistake there after the word "not". The test
 * <code>TestScriptExamples</code> finds them by this notation and compiles them.
 * </p>
 *
 * <p>
 * Model-facing English, like every tool answer: the model writes the same language whoever started
 * the run.
 * </p>
 */
public final class QueryLanguage {

	/**
	 * What a skill or a system prompt writes where the whole {@link #CHEAT_SHEET} belongs, see
	 * {@link #expand(String)}.
	 */
	public static final String CHEAT_SHEET_PLACEHOLDER = "<<QUERY_LANGUAGE_CHEAT_SHEET>>";

	/**
	 * What a skill or a system prompt writes where only the {@link #RULES} belong, see
	 * {@link #expand(String)}. A text with the {@link #CHEAT_SHEET_PLACEHOLDER} has them already.
	 */
	public static final String RULES_PLACEHOLDER = "<<QUERY_LANGUAGE_RULES>>";

	/** The rules of the language: how a script is written, without the functions. */
	public static final String RULES = """
		Language:
		- A script is one expression, without loops. A block computes in steps, its last expression is the result: ``{ a = 1; b = $a + 2; $b * 3 }``.
		- Bind a name without $, read it with $ every time: ``n -> $n.toLowerCase()``, not ``n -> n.toLowerCase()``; ``{ a = 1; $a + 1 }``, not ``{ a = 1; a + 1 }``.
		- A function of two values is ``a -> b -> $a + $b``, not ``(a, b) -> $a + $b``; call it with ``$f(1, 2)``. To accumulate: ``[1, 2, 3].reduce(0, sum -> x -> $sum + $x)``.
		- A list is ``[10, 20]``, its first element ``$list[0]``; null for an index outside the list.
		- A dictionary has quoted keys: ``{"open": 1, "total": 2}``. Read it with ``$map[$key]``, null for a missing key, not ``$map.get("open")``: get reads an attribute of an object.
		- Cases: ``switch ($n) { 1: "one"; 2: "two"; default: "many"; }``, with conditions ``switch { $n > 100: "big"; $n > 10: "medium"; default: "small"; }``. Every case ends with ;, also the last. No matching case and no default: null.
		- Conditions can be chained: ``$n > 100 ? "big" : $n > 10 ? "medium" : "small"``.
		- An attribute is read by a function with its qualified name, ``$x.get(`m:Item#name`)``, not ``$x.name``. Model names stand in backquotes: `module:Type`, `module:Type#attribute`, `module:Enum#VALUE`.
		- '..' returns the object it is called on, for several changes of one object: ``$x..set(`m:Item#name`, "A")..set(`m:Item#price`, 1)``.
		""";

	/** The {@link #RULES} and the functions for reading and computing. */
	public static final String READING = RULES + """
		Reading:
		- ``all(`m:Item`)`` - every instance of a type.
		- ``"Type:123".objectResolveKey()`` - the object with a known id, written exactly as your context or a tool answer gives it ('TypeName:id'); null if it does not exist or the user may not read it. Use it, never a search by name, for an object you already know.
		- ``$x.get(`m:Item#tags`)`` - an attribute value; a list for an attribute with several values.
		- ``$tag.referers(`m:Item#tags`)`` - the objects whose reference points to the tag.
		- ``$set.filter(x -> $x.get(`m:Item#price`) == 5)``, ``$set.map(x -> $x.get(`m:Item#name`))``, ``$set.size()``, ``$set.isEmpty()``, ``$set.firstElement()``, ``$set.singleElement()`` (fails for more than one), ``$set.toSet()`` (without duplicates).
		- Numbers of a set: ``$set.map(x -> $x.get(`m:Item#price`)).sum()``, also ``$numbers.max()``, ``$numbers.min()``, ``$numbers.average()`` - numbers only, not dates.
		- Sort: ``$set.sort((x -> $x.get(`m:Item#due`)).comparator())``, descending ``$set.sort((x -> $x.get(`m:Item#due`)).comparator().desc())``. The latest date is the first element of the descending sort.
		- Group: ``$set.groupBy(x -> $x.get(`m:Item#status`), g -> $g.size())`` - a dictionary from each value to the number of elements that have it; the second function may compute anything else from the group.
		- Conditions: ==, !=, <, <=, >, >=, && (or and), || (or or), !. An enumeration value is a literal, never a string: ``$x.get(`m:Item#status`) == `m:Status#OPEN` ``.
		- Texts: ``$s == "text"`` compares exactly, ``$s.isStringEqual("text")`` and ``$s.stringContains("part")`` ignore case; ``$s.toLowerCase()``, ``toString($x)`` for a label.
		- Dates: ``$d >= today()``. Months count from 0: ``date(2027, 4, 14)`` is 14 May 2027. Parts: ``$d.toUserCalendar().year()``, ``$d.toUserCalendar().month()`` (0 = January), ``$d.toUserCalendar().day()``. Thirty days later: ``$d.toUserCalendar().withDayAdded(30).toDate()``, likewise withMonthAdded and withYearAdded. The month as a text: ``dateFormat("yyyy-MM").format($d)``.
		- ``round(value: $n, digits: 2)``, ``$x.instanceOf(`m:Item`)``.
		- all() and references deliver every object the user may discover, also one the user may not read; an object the user may not discover is missing, so size() counts only the others. ``$set.filter(x -> $x.canRead())`` keeps only the objects the user may read.
		- Values per object: return the object itself, it is shown with its id; no function gives the id: ``all(`m:Item`).map(x -> {"item": $x, "price": $x.get(`m:Item#price`)})``.
		""";

	/** The functions for changing data, which only {@code changeData} runs. */
	public static final String WRITING = """
		Writing (changeData only):
		- ``$x.set(`m:Item#price`, 5)`` - replaces the value; a list for an attribute with several values. It replaces the whole value, also the elements that the user may not discover: set with a list that the script read, such as ``$x.set(`m:Item#tags`, $x.get(`m:Item#tags`).concat($tag))``, removes them.
		- ``$x.add(`m:Item#tags`, $tag)`` / ``$x.remove(`m:Item#tags`, $tag)`` - one element of such an attribute; all other elements stay. Use them to change single elements.
		- ``$set.foreach(x -> $x.set(`m:Item#price`, 5))`` - the same change on every element.
		- ``new(`m:Item`)``, or ``new(type: `m:Check`, context: $x)`` for a part of the item, placed with ``$x.add(`m:Item#checks`, $check)`` - or ``$x.set(`m:Item#summary`, $check)`` where it holds one.
		- all() misses the objects the script itself created: ``{ i = new(`m:Item`); all(`m:Item`).concat($i) }``.
		- A text in several languages: ``#('Summer party'@en, 'Sommerfest'@de)``.
		- ``$x.delete()``.
		Example - raise the price of every open item by 10 percent:
		  ``all(`m:Item`).filter(i -> $i.get(`m:Item#status`) == `m:Status#OPEN`).foreach(i -> $i.set(`m:Item#price`, round(value: $i.get(`m:Item#price`) * 1.1, digits: 2)))``
		Example - give each item its own value, chosen by its name (a dictionary, not nested conditions):
		  ``{ prices = {"A": 10, "B": 20}; all(`m:Item`).filter(i -> $prices[$i.get(`m:Item#name`)] != null).foreach(i -> $i.set(`m:Item#price`, $prices[$i.get(`m:Item#name`)])) }``
		Example - give every open item a new part:
		  ``all(`m:Item`).filter(i -> $i.get(`m:Item#status`) == `m:Status#OPEN`).foreach(i -> { c = new(type: `m:Check`, context: $i); $c.set(`m:Check#name`, "Review"); $i.add(`m:Item#checks`, $c) })``
		""";

	/** The whole sheet. */
	public static final String CHEAT_SHEET = READING + WRITING;

	private QueryLanguage() {
		// Constant holder.
	}

	/**
	 * The given text with {@link #CHEAT_SHEET} and {@link #RULES} in place of their placeholders.
	 *
	 * <p>
	 * So that a skill or an agent that teaches the language - the framework's, or an application's own
	 * - carries the text that is verified against the engine, rather than a copy that stops being true.
	 * </p>
	 *
	 * @param text
	 *        The content of a skill or a system prompt; may be <code>null</code>.
	 */
	public static String expand(String text) {
		if (text == null) {
			return null;
		}
		return text.replace(CHEAT_SHEET_PLACEHOLDER, CHEAT_SHEET.strip())
			.replace(RULES_PLACEHOLDER, RULES.strip());
	}
}
