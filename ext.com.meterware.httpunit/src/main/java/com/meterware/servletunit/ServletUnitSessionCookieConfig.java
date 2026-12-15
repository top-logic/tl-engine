/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.meterware.servletunit;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import jakarta.servlet.SessionCookieConfig;

/**
 * The {@link SessionCookieConfig} of a {@link ServletUnitServletContext}: like that of a container
 * whose application configures nothing, every property is unset until a test sets it.
 */
class ServletUnitSessionCookieConfig implements SessionCookieConfig {

	private String _name;

	private String _domain;

	private String _path;

	private String _comment;

	private boolean _httpOnly;

	private boolean _secure;

	private int _maxAge = -1;

	private final Map<String, String> _attributes = new LinkedHashMap<>();

	@Override
	public void setName(String name) {
		_name = name;
	}

	@Override
	public String getName() {
		return _name;
	}

	@Override
	public void setDomain(String domain) {
		_domain = domain;
	}

	@Override
	public String getDomain() {
		return _domain;
	}

	@Override
	public void setPath(String path) {
		_path = path;
	}

	@Override
	public String getPath() {
		return _path;
	}

	@Override
	@Deprecated(forRemoval = true)
	public void setComment(String comment) {
		_comment = comment;
	}

	@Override
	@Deprecated(forRemoval = true)
	public String getComment() {
		return _comment;
	}

	@Override
	public void setHttpOnly(boolean httpOnly) {
		_httpOnly = httpOnly;
	}

	@Override
	public boolean isHttpOnly() {
		return _httpOnly;
	}

	@Override
	public void setSecure(boolean secure) {
		_secure = secure;
	}

	@Override
	public boolean isSecure() {
		return _secure;
	}

	@Override
	public void setMaxAge(int maxAge) {
		_maxAge = maxAge;
	}

	@Override
	public int getMaxAge() {
		return _maxAge;
	}

	@Override
	public void setAttribute(String name, String value) {
		_attributes.put(name, value);
	}

	@Override
	public String getAttribute(String name) {
		return _attributes.get(name);
	}

	@Override
	public Map<String, String> getAttributes() {
		return Collections.unmodifiableMap(_attributes);
	}

}
