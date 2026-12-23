/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.security.selfservice.invitation;

import java.lang.reflect.Proxy;

import junit.framework.Test;
import junit.framework.TestSuite;

import jakarta.servlet.http.HttpServletRequest;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.layout.AbstractLayoutTest;

import com.top_logic.base.services.simpleajax.RequestLockFactory;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.layout.ControlScope;
import com.top_logic.layout.DialogWindowScope;
import com.top_logic.layout.WindowScope;
import com.top_logic.layout.basic.AbstractDisplayContext;
import com.top_logic.layout.basic.DummyDisplayContext;
import com.top_logic.layout.internal.SubsessionHandler;
import com.top_logic.mig.html.layout.MainLayout;
import com.top_logic.util.model.ModelService;

/**
 * Test for {@link CreateLoginHook}.
 */
@SuppressWarnings("javadoc")
public class TestCreateLoginHook extends AbstractLayoutTest {

	private String _token;

	private boolean _continued;

	private int _openedDialogs;

	/** The link of an invitation is handled by the hook, so that it requires no login. */
	public void testInvitationLink() {
		_token = "unknown";
		handleLogin();

		assertTrue(displayContext().get(SubsessionHandler.BOOKMARK_HANDLED));
		assertFalse("The message about the unknown invitation is displayed first.", _continued);
		assertEquals(1, _openedDialogs);
	}

	/** The link of an invitation opens it in a window that is already open, too. */
	public void testInvitationLinkInOpenWindow() {
		_token = "unknown";
		handleLink();

		assertTrue(displayContext().get(SubsessionHandler.BOOKMARK_HANDLED));
		assertEquals(1, _openedDialogs);
	}

	/** Any other link in an open window is left to the window. */
	public void testOtherLinkInOpenWindow() {
		handleLink();

		assertFalse(displayContext().get(SubsessionHandler.BOOKMARK_HANDLED));
		assertEquals(0, _openedDialogs);
		assertTrue(_continued);
	}

	private void handleLink() {
		newInteraction();
		new CreateLoginHook().handleLink(MainLayout.getMainLayout(displayContext()), () -> _continued = true);
	}

	/** Any other link is left to the following hooks. */
	public void testOtherLink() {
		handleLogin();

		assertFalse(displayContext().get(SubsessionHandler.BOOKMARK_HANDLED));
		assertTrue(_continued);
	}

	private void handleLogin() {
		newInteraction();
		new CreateLoginHook().handleLogin(MainLayout.getMainLayout(displayContext()), () -> _continued = true);
	}

	@Override
	protected AbstractDisplayContext createDisplayContext(ControlScope scope) {
		HttpServletRequest request = (HttpServletRequest) Proxy.newProxyInstance(getClass().getClassLoader(),
			new Class<?>[] { HttpServletRequest.class },
			(self, method, arguments) -> method.getName().equals("getParameter")
				&& arguments[0].equals(InvitationLink.INVITATION_PARAMETER) ? _token : null);
		WindowScope window = (WindowScope) Proxy.newProxyInstance(getClass().getClassLoader(),
			new Class<?>[] { DialogWindowScope.class },
			(self, method, arguments) -> {
				if (method.getName().equals("openDialog")) {
					_openedDialogs++;
				}
				return null;
			});
		DummyDisplayContext result = new DummyDisplayContext() {
			@Override
			public HttpServletRequest asRequest() {
				return request;
			}

			@Override
			public WindowScope getWindowScope() {
				return window;
			}
		};
		result.initScope(scope);
		return result;
	}

	public static Test suite() {
		return KBSetup.getSingleKBTest(ServiceTestSetup.createSetup(new TestSuite(TestCreateLoginHook.class),
			ModelService.Module.INSTANCE, PersonManager.Module.INSTANCE, RequestLockFactory.Module.INSTANCE,
			InvitationModule.Module.INSTANCE));
	}

}
