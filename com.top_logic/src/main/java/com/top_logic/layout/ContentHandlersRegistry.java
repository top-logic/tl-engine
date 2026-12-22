/*
 * SPDX-FileCopyrightText: 2010 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import jakarta.servlet.ServletException;
import jakarta.servlet.jsp.PageContext;

import com.top_logic.base.context.TLSessionContext;
import com.top_logic.base.context.TLSubSessionContext;
import com.top_logic.basic.CalledFromJSP;
import com.top_logic.basic.Logger;
import com.top_logic.basic.SessionContext;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.SubSessionContext;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.basic.sched.SchedulerService;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.knowledge.gui.layout.LayoutConfig;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.basic.DefaultDisplayContext;
import com.top_logic.layout.internal.SubsessionWindow;
import com.top_logic.layout.internal.WindowId;
import com.top_logic.layout.internal.WindowRegistry;
import com.top_logic.util.Resources;
import com.top_logic.util.TLContextManager;

/**
 * The class {@link ContentHandlersRegistry} is a registry to register top level
 * {@link ContentHandler}.
 * 
 * It is an {@link AbstractCompositeContentHandler} for technical reason, but does not handle any content.
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public class ContentHandlersRegistry extends WindowRegistry<SubsessionWindow> {

	private LayoutConfig _config = ApplicationConfig.getInstance().getConfig(LayoutConfig.class);

	/**
	 * Request parameter to specify an alternative layout.
	 */
	public static final String LAYOUT_PARAMETER = "layout";

	/**
	 * Request parameter to specify an alternative language.
	 * 
	 * <p>
	 * The value is a language tag such as <code>de</code> or <code>en-US</code>, with a hyphen
	 * before the country, see {@link Locale#toLanguageTag()}. It is matched against the supported
	 * locales of the application with {@link Resources#findSupportedLocale(String)}. A value
	 * matching none of them is ignored.
	 * </p>
	 */
	public static final String LANG_PARAMETER = "lang";

	/**
	 * Request parameter to specify an alternative timezone.
	 */
	public static final String ZONE_PARAMETER = "zone";

	/**
	 * Creates a {@link ContentHandlersRegistry}.
	 */
	public ContentHandlersRegistry() {
		super(SubsessionWindow.class);
	}

	private boolean checkSubsessionDeny(DisplayContext context) throws IOException {
		boolean deny = !allowSubsession();
		if (deny) {
			context.asResponse().sendRedirect(getSubsessionLocation(context));
		}
		return deny;
	}

	/**
	 * The configured location to redirect to, if a cloned application window is detected.
	 * 
	 * @see LayoutConfig#getSubsessionLocation()
	 */
	public static String getSubsessionLocation(DisplayContext context) {
		final LayoutConfig config = ApplicationConfig.getInstance().getConfig(LayoutConfig.class);
		return context.getContextPath() + "/" + config.getSubsessionLocation();
	}

	/**
	 * Whether a user can spawn a new subsession.
	 */
	@CalledFromJSP
	public static boolean allowSubsession(PageContext pageContext) {
		DisplayContext displayContext = DefaultDisplayContext.getDisplayContext(pageContext);
		ContentHandlersRegistry handlerRegistry = displayContext.getSessionContext().getHandlersRegistry();
		return handlerRegistry.allowSubsession();
	}

	private boolean allowSubsession() {
		int subsessionCount = getWindowCount();
		LayoutConfig config = ApplicationConfig.getInstance().getConfig(LayoutConfig.class);
		int maxSubsessionCount = config.getMaxSubsessionCount();
		return maxSubsessionCount <= 0 || subsessionCount < maxSubsessionCount;
	}

	@Override
	public void registerContentHandler(String id, ContentHandler handler) {
		throw new UnsupportedOperationException("Must not register additional handlers in the subsession registry.");
	}

	@Override
	public boolean deregisterContentHandler(ContentHandler handler) {
		final boolean result = super.deregisterContentHandler(handler);
		if (result) {
			checkUsed(getID(handler));
		}
		return result;
	}

	/**
	 * Drops all windows that display the application to another user than the given one.
	 * 
	 * <p>
	 * The component tree of a window is built for the user of its {@link TLSubSessionContext}. When
	 * another user logs in to the session, the window is built again on its next request. Windows
	 * of the given user are kept, {@link #notifyUnused(String)} is not called.
	 * </p>
	 * 
	 * @param session
	 *        The session this registry belongs to.
	 * @param user
	 *        The user logging in to the session.
	 */
	public void dropWindowsOfOtherUsers(TLSessionContext session, Person user) {
		for (SubsessionWindow window : new ArrayList<>(getHandlers())) {
			String windowName = getID(window);
			TLSubSessionContext subSession = session.getSubSession(windowName);
			if (subSession == null || user.equals(subSession.getPerson())) {
				continue;
			}
			if (super.deregisterContentHandler(window)) {
				session.removeSubSession(windowName);
			}
		}
	}

	private void checkUsed(String windowName) {
		if (!isInUse()) {
			notifyUnused(windowName);
		}
	}

	/**
	 * Hook method called after the last registered content handler has been removed and no more
	 * logins are pending.
	 * 
	 * @param windowName
	 *        The name of the window whose removal left this registry without windows. Its
	 *        {@link TLSubSessionContext} may still be registered in the {@link TLSessionContext}.
	 */
	protected void notifyUnused(String windowName) {
		// Hook for subclasses.
	}

	private boolean isInUse() {
		return hasWindows();
	}

	@Override
	protected void handleWindowNameCreation(DisplayContext context) throws IOException {
		if (checkSubsessionDeny(context)) {
			return;
		}

		super.handleWindowNameCreation(context);
	}

	@Override
	protected String getPreferredRawWindowName() {
		return StringServices.nonEmpty(_config.getStableWindowName());
	}

	@Override
	protected void redirectToWindowContent(DisplayContext context, WindowId windowId) throws IOException {
		if (getContentHandler(windowId.getWindowName()) == null) {
			if (checkSubsessionDeny(context)) {
				return;
			}
		}

		super.redirectToWindowContent(context, windowId);
	}

	@Override
	protected void dispatch(DisplayContext context, SubsessionWindow rootHandler, WindowId windowId,
			URLParser url) throws IOException, ServletException {
		TLSubSessionContext subSession;
		if (rootHandler == null) {
			rootHandler = startLogin(context, windowId);
			// subsession is created in startLogin().
			subSession = TLContextManager.getSession().getSubSession(windowId.getWindowName());
			TLContextManager.initLayoutContext(subSession, rootHandler);
		} else {
			subSession = TLContextManager.getSession().getSubSession(windowId.getWindowName());
		}

		context.installSubSessionContext(subSession);

		super.dispatch(context, rootHandler, windowId, url);
	}

	private SubsessionWindow startLogin(DisplayContext context, WindowId subsessionId) throws IOException {
		String layout = context.asRequest().getParameter(ContentHandlersRegistry.LAYOUT_PARAMETER);
		if (StringServices.isEmpty(layout)) {
			List<String> layouts = _config.getLayouts();
			if (layouts.isEmpty()) {
				throw new IOException("No layout found to instantiate.");
			}
			layout = layouts.get(0);
		}
		final TLSessionContext session = TLContextManager.getSession();

		Locale locale =
			Resources.findSupportedLocale(context.asRequest().getParameter(ContentHandlersRegistry.LANG_PARAMETER));
		TimeZone zone =
			zone(StringServices.nonEmpty(context.asRequest().getParameter(ContentHandlersRegistry.ZONE_PARAMETER)));

		return startLogin(session, layout, subsessionId, session.getOriginalUser(), locale, zone);
	}

	private TimeZone zone(String zone) {
		if (StringServices.isEmpty(zone)) {
			return null;
		}
		return TimeZone.getTimeZone(zone);
	}

	/**
	 * Creates a new {@link SubsessionWindow} to be "displayed" in a new browser window.
	 * 
	 * @param session
	 *        The {@link SessionContext} in which to create a new {@link SubSessionContext}.
	 * @param rootLayoutName
	 *        The layout name of the root layout to load in the new window.
	 * @param subsessionId
	 *        The {@link WindowId} that identifiers the browser window. The client must append the
	 *        {@link WindowId#getEncodedForm()} to the request URL.
	 * @param person
	 *        The account on behalf of which to create the new subsession.
	 * @param zone
	 *        The {@link TimeZone} to create the subsession for, or <code>null</code>, if the user's
	 *        default timezone should be used.
	 * @param locale
	 *        The {@link Locale} to use for the new subsession, or <code>null</code>, if the user's
	 *        default locale should be used.
	 * @return The newly created subsession. The first request to the new subsession must occur
	 *         within the next 30 seconds. Otherwise, the subsession is automatically destroyed.
	 */
	public SubsessionWindow startLogin(TLSessionContext session, String rootLayoutName, final WindowId subsessionId,
			Person person, Locale locale, TimeZone zone) {
		SubsessionWindow.Factory factory = windowFactory();
		final String handlerId = subsessionId.getWindowName();
		Runnable cancelTimeout = new Runnable() {
			@Override
			public void run() {
				Logger.info("Canceled login request after timeout.", ContentHandlersRegistry.class);
				loginCanceled(subsessionId, session);
			}
		};
		ScheduledFuture<?> cancelTimer =
			SchedulerService.getInstance().schedule(cancelTimeout, 30, TimeUnit.SECONDS);

		SubsessionWindow login = factory.createWindow(this, subsessionId, rootLayoutName, cancelTimer);

		SubsessionWindow existing = registerIfAbsent(handlerId, login);
		boolean success = existing == null;
		SubsessionWindow result = success ? login : existing;
		if (!success) {
			cancelTimer.cancel(false);
		} else {
			TLSubSessionContext subSession = session.getSubSession(handlerId);
			if (subSession == null) {
				subSession = (TLSubSessionContext) ThreadContextManager.getManager().newSubSessionContext();
				subSession.setSessionContext(session);
				subSession = session.setIfAbsent(handlerId, subSession);
				subSession.setPerson(person);
				if (locale != null) {
					subSession.setCurrentLocale(locale);
				}
				if (zone != null) {
					subSession.setCurrentTimeZone(zone);
				}
				HistoryUtils.moveToCurrentRevision(subSession);
			}
		}

		return result;
	}

	private SubsessionWindow.Factory windowFactory() {
		PolymorphicConfiguration<? extends SubsessionWindow.Factory> factory = _config.getWindowFactory();
		if (factory == null) {
			throw new IllegalStateException(
				"The application displays no layouts, no '" + LayoutConfig.WINDOW_FACTORY + "' is configured.");
		}
		return TypedConfigUtil.createInstance(factory);
	}

	/**
	 * Removes a window that was not requested in time, unless another window has been registered
	 * under its name in the meantime.
	 */
	void loginCanceled(WindowId subsessionId, TLSessionContext session) {
		String windowName = subsessionId.getWindowName();
		SubsessionWindow login = getContentHandler(windowName);
		if (login == null || login.getWindowId() != subsessionId) {
			return;
		}
		session.removeSubSession(windowName);
		deregisterContentHandler(login);
	}

}
