/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tool.boundsec.config;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

import com.top_logic.basic.col.DescendantDFSIterator;
import com.top_logic.mig.html.layout.ComponentName;
import com.top_logic.mig.html.layout.LayoutConfigTree;
import com.top_logic.mig.html.layout.LayoutConfigTreeNode;
import com.top_logic.tool.boundsec.BoundCommandGroup;
import com.top_logic.tool.boundsec.compound.CompoundSecurityLayout;
import com.top_logic.tool.boundsec.gui.profile.CommandGroupCollector;
import com.top_logic.tool.boundsec.gui.profile.ImplicitReadRights;
import com.top_logic.tool.boundsec.wrap.BoundedRole;
import com.top_logic.tool.boundsec.wrap.PersBoundComp;

/**
 * {@link AccessViews} defined by the security layouts of {@link LayoutConfigTree}s.
 *
 * @see ImplicitReadRights
 */
public class LayoutAccessViews implements AccessViews {

	private final Collection<LayoutConfigTree> _layoutTrees;

	private final Map<ComponentName, LayoutConfigTreeNode> _definingNodes;

	/**
	 * Creates a {@link LayoutAccessViews}.
	 *
	 * @param layoutTrees
	 *        The layouts of the application.
	 */
	public LayoutAccessViews(Collection<LayoutConfigTree> layoutTrees) {
		_layoutTrees = layoutTrees;
		_definingNodes = securityDefiningNodes(layoutTrees);
	}

	@Override
	public Collection<BoundCommandGroup> getCommandGroups(PersBoundComp view) {
		LayoutConfigTreeNode node = _definingNodes.get(view.getIdentifier());
		return node == null ? null : CommandGroupCollector.collectNonSystemGroups(node);
	}

	@Override
	public void addImplicitReadRights(BoundedRole role, Collection<PersBoundComp> added) {
		for (LayoutConfigTree tree : _layoutTrees) {
			ImplicitReadRights.addImplicitReadRights(tree, role, added);
		}
	}

	/**
	 * The nodes of the given trees that define the security of a {@link PersBoundComp}, indexed
	 * by the {@link PersBoundComp#getIdentifier() identifier} of their {@link PersBoundComp}.
	 *
	 * <p>
	 * A security layout that delegates its security to a different security layout is not
	 * contained.
	 * </p>
	 */
	public static Map<ComponentName, LayoutConfigTreeNode> securityDefiningNodes(
			Collection<LayoutConfigTree> layoutTrees) {
		Map<ComponentName, LayoutConfigTreeNode> result = new HashMap<>();
		for (LayoutConfigTree tree : layoutTrees) {
			DescendantDFSIterator<LayoutConfigTreeNode> nodes =
				new DescendantDFSIterator<>(tree, tree.getRoot(), true);
			while (nodes.hasNext()) {
				LayoutConfigTreeNode node = nodes.next();
				if (!(node.getConfig() instanceof CompoundSecurityLayout.Config)) {
					continue;
				}
				PersBoundComp secComp = node.getSecurityComponent();
				if (secComp == null) {
					continue;
				}
				if (!node.getConfig().getName().qualifiedName().equals(secComp.getName())) {
					// Security is delegated to a different component.
					continue;
				}
				result.putIfAbsent(secComp.getIdentifier(), node);
			}
		}
		return result;
	}

}
