/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.wysiwyg.ui;

import java.util.Map;
import java.util.Set;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.mig.html.layout.LayoutComponent;
import com.top_logic.mig.html.layout.MainLayout;
import com.top_logic.model.TLType;
import com.top_logic.tool.boundsec.BoundCheckerComponent;
import com.top_logic.tool.boundsec.BoundCommandGroup;
import com.top_logic.tool.boundsec.BoundObject;
import com.top_logic.tool.boundsec.BoundRole;

/**
 * The components for a test that shows or follows an object link: the component that shows the
 * link, and the view that a click on the link opens the object in.
 *
 * <p>
 * With the default open command, a display offers a link, and a click follows it, only if the goto
 * check of the view that would show the object allows it, see
 * {@link OpenTLObjectLink#opener(com.top_logic.layout.DisplayContext, com.top_logic.layout.Control)}.
 * A test layout has no view for the objects of a test. So the test gives the component that shows
 * the link a {@link View} as its goto target. The goto of a click sets the object as model of the
 * view.
 * </p>
 */
public class ObjectLinkViews {

	/**
	 * Adds the given view and a component to the given main layout, whose goto target for the
	 * objects of the given type is the view.
	 *
	 * <p>
	 * A test makes this component the context component of its display context, so that the
	 * display and a click on a link use it as the component that shows the link.
	 * </p>
	 */
	public static LayoutComponent addDeparture(MainLayout mainLayout, TLType type, View view)
			throws ConfigurationException {
		add(mainLayout, view);
		return add(mainLayout, new Departure(Map.of(type, view)));
	}

	private static LayoutComponent add(MainLayout mainLayout, LayoutComponent component) {
		mainLayout.addComponent(component);
		// The test layout is rendered already. The rendering puts each component into the frame of
		// its window, so this is done here for the new component.
		component.getEnclosingFrameScope().setUrlContext(mainLayout.getEnclosingFrameScope());
		return component;
	}

	/**
	 * A view that shows each object to each user, as a view without access checks.
	 */
	public static View viewForAll() throws ConfigurationException {
		return new View(null);
	}

	/**
	 * A view that shows an object to a user who has one of the given roles on the object.
	 */
	public static View viewFor(Set<? extends BoundRole> roles) throws ConfigurationException {
		return new View(roles);
	}

	/**
	 * A component that names a view as goto target, without the configuration that a layout
	 * resolves.
	 */
	private static class Departure extends LayoutComponent {

		private final Map<TLType, LayoutComponent> _gotoTargets;

		Departure(Map<TLType, LayoutComponent> gotoTargets) throws ConfigurationException {
			super(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY,
				TypedConfiguration.newConfigItem(LayoutComponent.Config.class));
			_gotoTargets = gotoTargets;
		}

		@Override
		public Map<TLType, LayoutComponent> getGotoTargets() {
			return _gotoTargets;
		}

	}

	/**
	 * A view with access rights of its own: the roles that may see an object in it.
	 */
	public static class View extends LayoutComponent implements BoundCheckerComponent {

		private final Set<? extends BoundRole> _roles;

		View(Set<? extends BoundRole> roles) throws ConfigurationException {
			super(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY,
				TypedConfiguration.newConfigItem(LayoutComponent.Config.class));
			_roles = roles;
		}

		@Override
		public BoundObject getSecurityObject(BoundCommandGroup commandGroup, Object potentialModel) {
			if (_roles == null) {
				// A view without a security object checks no access rights.
				return null;
			}
			// The roles are checked on the shown object itself.
			return (BoundObject) potentialModel;
		}

		@Override
		public Set<? extends BoundRole> getRolesForCommandGroup(BoundCommandGroup commandGroup) {
			return _roles == null ? Set.of() : _roles;
		}

	}

}
