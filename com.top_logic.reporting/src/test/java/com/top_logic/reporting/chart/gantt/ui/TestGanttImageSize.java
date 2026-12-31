/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.reporting.chart.gantt.ui;

import java.util.Date;

import junit.framework.Test;

import test.com.top_logic.layout.TestControl;

import com.top_logic.layout.tree.model.DefaultMutableTLTreeNode;
import com.top_logic.layout.tree.model.TreeBuilder;
import com.top_logic.model.TLClassifier;
import com.top_logic.reporting.chart.gantt.component.builder.GanttNodeBuilder;
import com.top_logic.reporting.chart.gantt.model.GanttRow;

/**
 * Tests the limit for the size of the image an {@link AbstractGanttChartCreator} draws.
 */
@SuppressWarnings("javadoc")
public class TestGanttImageSize extends TestControl {

	/** An image of this width and height has exactly 100 MB with 4 bytes per pixel. */
	private static final int LIMIT = 5 * 1024;

	private AbstractGanttChartCreator _creator;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_creator = new TestingChartCreator();
	}

	@Override
	protected void tearDown() throws Exception {
		_creator = null;
		super.tearDown();
	}

	public void testAllowed() {
		assertTrue(_creator.isImageSizeAllowed(800, 600));
		assertTrue(_creator.isImageSizeAllowed(LIMIT, LIMIT - 1));
		assertTrue(_creator.isImageSizeAllowed(LIMIT, LIMIT));
	}

	public void testTooLarge() {
		assertFalse(_creator.isImageSizeAllowed(LIMIT, LIMIT + 1));
		assertFalse(_creator.isImageSizeAllowed(LIMIT + 1, LIMIT));
	}

	/** The size of the image in bytes exceeds the range of an <code>int</code>. */
	public void testNoOverflow() {
		assertFalse(_creator.isImageSizeAllowed(1 << 16, 1 << 16));
	}

	/** Test suite with the services required for layout tests. */
	public static Test suite() {
		return TestControl.suite(TestGanttImageSize.class);
	}

	private static class TestingChartCreator extends AbstractGanttChartCreator {

		TestingChartCreator() {
			super();
		}

		@Override
		protected TLClassifier getStateFromBusinessObject(Object businessObject) {
			return null;
		}

		@Override
		protected Object getStateLinkObjectFromBusinessObject(Object businessObject) {
			return null;
		}

		@Override
		protected GanttNodeBuilder getNodeBuilder() {
			return null;
		}

		@Override
		protected TreeBuilder<DefaultMutableTLTreeNode> getTreeBuilder(GanttChartCreatorFields cf) {
			return null;
		}

		@Override
		protected Date createTargetDate(GanttChartCreatorFields cf) {
			return null;
		}

		@Override
		protected Object getDateLinkObjectFromNode(GanttRow row, boolean isStartDateColumn) {
			return null;
		}

		@Override
		protected Object getResponsibleFromBusinessObject(Object businessObject) {
			return null;
		}

	}

}
