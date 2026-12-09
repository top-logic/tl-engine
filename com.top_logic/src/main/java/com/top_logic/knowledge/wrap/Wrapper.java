/*
 * SPDX-FileCopyrightText: 2002 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.wrap;

import com.top_logic.model.TLNamed;
import com.top_logic.model.TLObject;

/**
 * A persistent {@link TLObject} that has a {@link TLNamed name} and takes part in the
 * {@link WrapperLifecycle life cycle} of its knowledge item.
 * 
 * <p>
 * Attribute values are accessed through the {@link TLObject} API.
 * </p>
 * 
 * @author    <a href="mailto:mga@top-logic.com">Michael Gänsler</a>
 */
public interface Wrapper extends TLNamed, WrapperLifecycle {

}
