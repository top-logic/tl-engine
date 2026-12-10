/*
 * SPDX-FileCopyrightText: 2019 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.wysiwyg.ui;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import javax.swing.DefaultListModel;
import javax.swing.ListModel;

import com.top_logic.element.layout.meta.search.quick.AbstractSearchCommand;
import com.top_logic.knowledge.wrap.Wrapper;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.LabelComparator;
import com.top_logic.layout.form.model.StringField;
import com.top_logic.layout.list.model.ListModelUtilities;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.model.TLObject;
import com.top_logic.tool.boundsec.HandlerResult;

/**
 * Command to perform a full-text object search.
 *
 * @author <a href="mailto:sfo@top-logic.com">Sven Förster</a>
 */
public class ObjectSearchCommand extends AbstractSearchCommand {

	private final ListModel<Wrapper> _listModel;

	/**
	 * Creates a {@link ObjectSearchCommand} for the given {@link StringField} and options.
	 * 
	 * @param searchField
	 *        The search pattern field.
	 * @param listModel
	 *        Model of the options.
	 * @param searchConfig
	 *        Configuration of the search.
	 */
	public ObjectSearchCommand(StringField searchField, ListModel<Wrapper> listModel, SearchConfig searchConfig) {
		super(searchField::getAsString, searchConfig);
		_listModel = listModel;
	}

	@Override
	protected HandlerResult displayResult(DisplayContext context, List<Object> searchResult) {
		List<TLObject> newSearchResult = filterSearchResult(searchResult);
		ListModelUtilities.replaceAll((DefaultListModel<Wrapper>) _listModel, newSearchResult);
		return HandlerResult.DEFAULT_RESULT;
	}

	/**
	 * The objects of the given search result, without the hint
	 * {@link AbstractSearchCommand#MORE_RESULTS_REFINE_SEARCH}.
	 * 
	 * <p>
	 * The search itself restricts the objects of a type to those found by the texts of its
	 * configured search attributes, see
	 * {@link com.top_logic.element.layout.meta.search.quick.AbstractSearchCommand.SearchConfig#getSearchAttributes()}.
	 * </p>
	 */
	private List<TLObject> filterSearchResult(List<Object> searchResult) {
		List<TLObject> result = new ArrayList<>(searchResult.size());
		for (Object element : searchResult) {
			if (element instanceof TLObject object) {
				result.add(object);
			}
		}
		return result;
	}

	/**
	 * Sorts the list of search results by their label from a to z.
	 * 
	 * @param searchResult
	 *        List of found objects from the full text object search.
	 */
	@Override
	protected void sortResult(List<Object> searchResult) {
		Collections.sort(searchResult, LabelComparator.newInstance(MetaLabelProvider.INSTANCE));
	}

}
