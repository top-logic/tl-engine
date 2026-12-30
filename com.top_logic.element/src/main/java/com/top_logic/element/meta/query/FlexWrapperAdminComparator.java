/*
 * SPDX-FileCopyrightText: 2008 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.meta.query;

import java.util.Comparator;

import com.top_logic.knowledge.wrap.Wrapper;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.LabelComparator;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.util.TLCollator;
import com.top_logic.util.TLContext;

/**
 * Compares two {@link Wrapper}s. They are sorted first by creator (current user comes first) and
 * then by name, both in the language of the current user.
 * 
 * @author <a href="mailto:tbe@top-logic.com">tbe</a>
 */
public class FlexWrapperAdminComparator implements Comparator {

	/** Singleton {@link FlexWrapperAdminComparator} instance. */
	public static final FlexWrapperAdminComparator INSTANCE = new FlexWrapperAdminComparator();

	@Override
	public int compare(Object o1, Object o2) {

	    Person currentUser = TLContext.getContext().getCurrentPersonWrapper();
		Wrapper sq1 = (Wrapper) o1;
		Wrapper sq2 = (Wrapper) o2;
		
		{
			Person creator1 = sq1.tCreator();
			Person creator2 = sq2.tCreator();
			
			if (currentUser == creator1 && currentUser == creator2) {
				return compareByLabel(sq1, sq2);
			}
			else if (creator1 == currentUser) {
				return -1;
			}
			else if (creator2 == currentUser) {
				return 1;
			}
			else {
				String n1 = creator1.getFullName();
				String n2 = creator2.getFullName();
			    
		        int res = TLCollator.current().compare(n1, n2);
		        if (res == 0) {
		            return compareByLabel(sq1, sq2);
		        }
		        return res;
			}
		}
	}

	private static int compareByLabel(Wrapper sq1, Wrapper sq2) {
		return LabelComparator.newInstance(MetaLabelProvider.INSTANCE).compare(sq1, sq2);
	}
}
