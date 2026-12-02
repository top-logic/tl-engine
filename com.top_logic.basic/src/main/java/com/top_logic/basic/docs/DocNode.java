/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.docs;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A node of a Markdown document tree ({@link DocTree}): an article (a page), a chapter grouping
 * articles, or the root of the tree.
 *
 * <p>
 * Two nodes are equal if they have the same {@link #getName() name}, so a node found in a newly
 * loaded documentation stands for the node of the same name found before.
 * </p>
 */
public final class DocNode {

	private final DocTree _tree;

	private final String _name;

	private final boolean _chapter;

	private String _title;

	private String _description = "";

	private Integer _order;

	private String _text;

	private String _module;

	private String _path;

	private String _number = "";

	private DocNode _parent;

	private final List<DocNode> _children = new ArrayList<>();

	DocNode(DocTree tree, String name, boolean chapter) {
		_tree = tree;
		_name = name;
		_chapter = chapter;
		_title = lastSegment(name);
	}

	/**
	 * The tree this node belongs to.
	 */
	public DocTree getTree() {
		return _tree;
	}

	/**
	 * The name of the node: the path of the article file relative to the root of the tree without
	 * {@value DocTree#DOC_SUFFIX}, the path of the folder for a chapter, and the empty string for
	 * the root.
	 */
	public String getName() {
		return _name;
	}

	/**
	 * The folder relative links and images of the text of this node are resolved against: the
	 * folder of the article file, for a chapter the folder of the chapter itself. Empty for the
	 * root folder.
	 */
	public String getFolder() {
		if (_chapter) {
			return _name;
		}
		int separator = _name.lastIndexOf('/');
		return separator < 0 ? "" : _name.substring(0, separator);
	}

	/**
	 * Whether this node is a chapter (a folder of articles) rather than an article.
	 */
	public boolean isChapter() {
		return _chapter;
	}

	/**
	 * The title: the text of the first top-level heading of the article (for a chapter: of its
	 * {@value DocTree#CHAPTER_FILE}), the last segment of the name if there is none.
	 */
	public String getTitle() {
		return _title;
	}

	/**
	 * What the article is about or when to read it, from its front matter; empty if it gives none.
	 */
	public String getDescription() {
		return _description;
	}

	/**
	 * The Markdown text without front matter; for a chapter the text of its
	 * {@value DocTree#CHAPTER_FILE}, {@code null} if it has none.
	 */
	public String getText() {
		return _text;
	}

	/**
	 * Where the file of this node comes from: the module, if it can be told, and the location of the
	 * file in its {@link DocSource}, e.g. {@code tl-layout-view: META-INF/tl-docs/view-layer/tables.md}.
	 * {@code null} for a chapter without {@value DocTree#CHAPTER_FILE}.
	 *
	 * @see DocFile#location()
	 */
	public String getSource() {
		if (_path == null) {
			return null;
		}
		return _module == null ? _path : _module + ": " + _path;
	}

	/**
	 * The module the file of this node comes from, {@code null} if it cannot be told, and for a
	 * chapter without {@value DocTree#CHAPTER_FILE}.
	 *
	 * @see DocFile#module()
	 */
	public String getModule() {
		return _module;
	}

	/**
	 * The section number of this node: its position among the entries of its chapter, after the
	 * number of the chapter, e.g. {@code 1.3}. Empty for the root.
	 */
	public String getNumber() {
		return _number;
	}

	/**
	 * The chapter this node belongs to, {@code null} for the root.
	 */
	public DocNode getParent() {
		return _parent;
	}

	/**
	 * The chapters and articles of this chapter, ordered by their front matter {@code order}, then
	 * by title. Empty for an article.
	 */
	public List<DocNode> getChildren() {
		return Collections.unmodifiableList(_children);
	}

	/**
	 * The order key from the front matter, {@code null} if none is given.
	 */
	Integer getOrder() {
		return _order;
	}

	void setContent(String title, String description, Integer order, String text) {
		if (title != null) {
			_title = title;
		}
		_description = description;
		_order = order;
		_text = text;
	}

	void setSource(String module, String path) {
		_module = module;
		_path = path;
	}

	void addChild(DocNode child) {
		child._parent = this;
		_children.add(child);
	}

	/**
	 * Orders the entries of this chapter and numbers this node and all nodes below it.
	 */
	void arrange(String number) {
		_number = number;
		_children.sort((a, b) -> {
			Integer orderA = a.getOrder();
			Integer orderB = b.getOrder();
			if (orderA != null || orderB != null) {
				if (orderA == null) {
					return 1;
				}
				if (orderB == null) {
					return -1;
				}
				int result = Integer.compare(orderA, orderB);
				if (result != 0) {
					return result;
				}
			}
			return String.CASE_INSENSITIVE_ORDER.compare(a.getTitle(), b.getTitle());
		});
		for (int n = 0; n < _children.size(); n++) {
			_children.get(n).arrange((number.isEmpty() ? "" : number + ".") + (n + 1));
		}
	}

	private static String lastSegment(String name) {
		return name.substring(name.lastIndexOf('/') + 1);
	}

	@Override
	public boolean equals(Object obj) {
		return obj instanceof DocNode other && other._name.equals(_name);
	}

	@Override
	public int hashCode() {
		return _name.hashCode();
	}

	@Override
	public String toString() {
		return _name;
	}

}
