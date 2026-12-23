/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.demo.react;

import java.io.InputStream;
import java.util.List;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.xpath.XPathFactory;

import junit.framework.Test;

import org.w3c.dom.Document;

import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.basic.FileManager;
import com.top_logic.dob.meta.MOClass;
import com.top_logic.dob.meta.MOReference;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.view.ViewLoader;

/**
 * Test of the view <code>demo/database-columns-demo.view.xml</code>, with the scripts and the data
 * file this application ships.
 */
@SuppressWarnings("javadoc")
public class TestDatabaseColumnsDemo extends AbstractSearchExpressionTest {

	private static final String VIEW = "demo/database-columns-demo.view.xml";

	private static final String DATA = "/WEB-INF/data/Z18-library-demo.objects.xml";

	private static final String BOOKS = "all(`demo.library:Book`)";

	private static final String FIRST_EDITION = BOOKS + ".filter(b -> $b.get(`demo.library:Book#shelfMark`) == 'GA 12').singleElement()";

	private static final String CHAPTERS = FIRST_EDITION + ".get(`demo.library:Book#chapters`)";

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		change("file -> $file.instanceImport()", FileManager.getInstance().getData(DATA));
	}

	@Override
	protected void tearDown() throws Exception {
		change("x -> " + BOOKS + ".delete()", (Object) null);
		super.tearDown();
	}

	/** The views can be displayed. */
	public void testViews() throws Exception {
		for (String view : List.of(VIEW, "demo/create-book.view.xml", "demo/create-chapter.view.xml",
			"demo/edit-chapter.view.xml")) {
			assertNotNull(view, ViewLoader.loadView(ViewLoader.fullPath(view)));
		}
	}

	/** The tables and columns follow from the model alone. */
	public void testColumns() throws Exception {
		MOClass book = (MOClass) kb().getMORepository().getMetaObject("DemoLibraryBook");
		for (String column : List.of("title", "subtitle", "SIGNATURE", "pages", "published", "summary")) {
			assertNotNull(column, book.getAttributeOrNull(column));
		}
		assertTrue(book.getAttribute("previousEdition") instanceof MOReference);
		assertNull(book.getAttributeOrNull("remark"));
		assertNull(book.getAttributeOrNull("shelfMark"));
		assertNotNull(((MOClass) kb().getMORepository().getMetaObject("DemoLibraryChapter")).getAttributeOrNull("title"));

		kb().refetch();
		assertEquals(List.of("On loan until spring", "Herbs in the Garden"), execute(search(
			"{ b = " + BOOKS + ".filter(b -> $b.get(`demo.library:Book#shelfMark`) == 'GA 12a').singleElement();"
				+ "[$b.get(`demo.library:Book#remark`), $b.get(`demo.library:Book#previousEdition`).get(`demo.library:Book#title`)]; }")));
	}

	/** The commands "Move up" and "Move down" and dragging a row re-order the chapters. */
	public void testReorder() throws Exception {
		assertChapters("Soil", "Sowing", "Harvest");

		move("Move up", "Harvest");
		assertChapters("Soil", "Harvest", "Sowing");

		move("Move down", "Soil");
		assertChapters("Harvest", "Soil", "Sowing");

		drop("Sowing", "Harvest");
		assertChapters("Sowing", "Harvest", "Soil");

		drop("Sowing", null);
		assertChapters("Harvest", "Soil", "Sowing");
	}

	/** A deleted book takes its chapters with it, another book that names it keeps existing. */
	public void testDelete() throws Exception {
		change("x -> " + FIRST_EDITION + ".delete()", (Object) null);

		assertEquals(1, ((Number) execute(search(BOOKS + ".size()"))).intValue());
		assertEquals(4, ((Number) execute(search("all(`demo.library:Chapter`).size()"))).intValue());
		assertNull(execute(search(BOOKS + ".singleElement().get(`demo.library:Book#previousEdition`)")));
	}

	private void move(String command, String title) throws Exception {
		change("chapter -> " + script("//generic-command[label/en='" + command + "']//execute-script/function"),
			chapter(title));
	}

	private void drop(String title, String before) throws Exception {
		change("chapters -> before -> book -> " + script("//drop//execute-script/function"), List.of(chapter(title)),
			before == null ? null : chapter(before), execute(search(FIRST_EDITION)));
	}

	private Object chapter(String title) throws Exception {
		return execute(search(
			"title -> " + CHAPTERS + ".filter(c -> $c.get(`demo.library:Chapter#title`) == $title).singleElement()"),
			title);
	}

	private void assertChapters(String... titles) throws Exception {
		assertEquals(List.of(titles), execute(search(CHAPTERS + ".map(c -> $c.get(`demo.library:Chapter#title`))")));
	}

	/** The script at the given place of the shipped view. */
	private static String script(String xpath) throws Exception {
		try (InputStream in = FileManager.getInstance().getStream(ViewLoader.fullPath(VIEW))) {
			Document view = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(in);
			String result = XPathFactory.newInstance().newXPath().evaluate(xpath, view);
			assertFalse("No script at: " + xpath, result.isBlank());
			return result;
		}
	}

	private void change(String script, Object... arguments) throws Exception {
		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			execute(search(script), arguments);
			tx.commit();
		}
	}

	public static Test suite() {
		return suite(TestDatabaseColumnsDemo.class);
	}

}
