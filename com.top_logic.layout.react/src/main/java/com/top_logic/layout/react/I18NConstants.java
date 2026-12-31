/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react;

import com.top_logic.basic.i18n.CustomKey;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.basic.util.ResKey2;
import com.top_logic.basic.util.ResKey3;
import com.top_logic.layout.I18NConstantsBase;

/**
 * I18N constants for the React integration module.
 */
public class I18NConstants extends I18NConstantsBase {

	/**
	 * @en React control value changed.
	 */
	public static ResKey REACT_VALUE_CHANGED;

	/**
	 * @en Control not found: {0}
	 */
	public static ResKey1 ERROR_CONTROL_NOT_FOUND__ID;

	/**
	 * @en Command execution failed: {0}
	 */
	public static ResKey1 ERROR_COMMAND_FAILED__MSG;

	/**
	 * @en The command failed.
	 */
	public static ResKey ERROR_COMMAND_FAILED;

	/**
	 * @en Files up to {0} can be uploaded.
	 */
	public static ResKey1 ERROR_UPLOAD_TOO_LARGE__LIMIT;

	/**
	 * @en Folders cannot be uploaded: {0}
	 */
	public static ResKey1 ERROR_UPLOAD_FOLDER__NAMES;

	/**
	 * @en React button clicked.
	 */
	public static ResKey REACT_BUTTON_CLICK;

	/**
	 * @en React toggle button clicked.
	 */
	public static ResKey REACT_TOGGLE_BUTTON_CLICK;

	/**
	 * @en Internal error in React integration.
	 */
	public static ResKey ERROR_INTERNAL;

	/**
	 * @en The requested view is currently not available.
	 */
	public static ResKey ERROR_NAVIGATION_NOT_AVAILABLE;

	/**
	 * @en Tab selected.
	 */
	public static ResKey REACT_TAB_SELECTED;

	/**
	 * @en Audio upload failed.
	 */
	public static ResKey AUDIO_UPLOAD_FAILED;

	/**
	 * @en File upload failed.
	 */
	public static ResKey FILE_UPLOAD_FAILED;

	/**
	 * @en Nothing was added: at most {0} values are allowed. {1} selected, room for {2}.
	 */
	public static ResKey3 ERROR_TOO_MANY_VALUES_ADDED__MAX_SELECTED_ROOM;

	/**
	 * @en No file data received.
	 */
	public static ResKey ERROR_NO_FILE_DATA_RECEIVED;

	/**
	 * @en Download data cleared.
	 */
	public static ResKey REACT_DOWNLOAD_CLEAR;

	/**
	 * @en Split panel resized.
	 */
	public static ResKey REACT_SPLIT_PANEL_RESIZE;

	/**
	 * @en Deck pane child selected.
	 */
	public static ResKey REACT_DECK_PANE_SELECT;

	/**
	 * @en Panel minimize toggled.
	 */
	public static ResKey REACT_PANEL_TOGGLE_MINIMIZE;

	/**
	 * @en Panel maximize toggled.
	 */
	public static ResKey REACT_PANEL_TOGGLE_MAXIMIZE;

	/**
	 * @en Panel popped out.
	 */
	public static ResKey REACT_PANEL_POP_OUT;

	/**
	 * @en Photo upload failed.
	 */
	public static ResKey PHOTO_UPLOAD_FAILED;

	/**
	 * @en Breadcrumb item navigated.
	 */
	public static ResKey REACT_BREADCRUMB_NAVIGATE;

	/**
	 * @en Sidebar item selected.
	 */
	public static ResKey REACT_SIDEBAR_ITEM_SELECTED;

	/**
	 * @en Sidebar command executed.
	 */
	public static ResKey REACT_SIDEBAR_COMMAND_EXECUTED;

	/**
	 * @en Sidebar collapse toggled.
	 */
	public static ResKey REACT_SIDEBAR_COLLAPSE_TOGGLED;

	/**
	 * @en Sidebar group toggled.
	 */
	public static ResKey REACT_SIDEBAR_GROUP_TOGGLED;

	/**
	 * @en Bottom bar item selected.
	 */
	public static ResKey REACT_BOTTOM_BAR_SELECT;

	/**
	 * @en Dialog closed.
	 */
	public static ResKey REACT_DIALOG_CLOSE;

	/**
	 * @en Drawer closed.
	 */
	public static ResKey REACT_DRAWER_CLOSE;

	/**
	 * @en Snackbar dismissed.
	 */
	public static ResKey REACT_SNACKBAR_DISMISS;

	/**
	 * @en Menu item selected.
	 */
	public static ResKey REACT_MENU_SELECT;

	/**
	 * @en Menu closed.
	 */
	public static ResKey REACT_MENU_CLOSE;

	// -- Sidebar client-side i18n keys --

	/**
	 * @en Sidebar navigation
	 */
	@CustomKey("js.sidebar.ariaLabel")
	public static ResKey JS_SIDEBAR_ARIA_LABEL;

	/**
	 * @en Expand sidebar
	 */
	@CustomKey("js.sidebar.expand")
	public static ResKey JS_SIDEBAR_EXPAND;

	/**
	 * @en Collapse sidebar
	 */
	@CustomKey("js.sidebar.collapse")
	public static ResKey JS_SIDEBAR_COLLAPSE;

	/**
	 * @en Open navigation
	 */
	@CustomKey("js.sidebar.openDrawer")
	public static ResKey JS_SIDEBAR_OPEN_DRAWER;

	/**
	 * @en Bottom navigation
	 */
	@CustomKey("js.bottomBar.ariaLabel")
	public static ResKey JS_BOTTOM_BAR_ARIA_LABEL;

	// -- Dialog client-side i18n keys --

	/**
	 * @en Close
	 */
	@CustomKey("js.dialog.close")
	public static ResKey JS_DIALOG_CLOSE;

	// -- Drawer client-side i18n keys --

	/**
	 * @en Close
	 */
	@CustomKey("js.drawer.close")
	public static ResKey JS_DRAWER_CLOSE;

	// -- Side rail client-side i18n keys --

	/**
	 * @en Sections
	 */
	@CustomKey("js.sideRail.strip")
	public static ResKey JS_SIDE_RAIL_STRIP;

	/**
	 * @en Width of the side column
	 */
	@CustomKey("js.sideRail.resize")
	public static ResKey JS_SIDE_RAIL_RESIZE;

	// -- Client-side i18n keys (js.* prefix, names match keys used by React controls) --

	/**
	 * @en Play audio
	 */
	@CustomKey("js.audioPlayer.play")
	public static ResKey JS_AUDIO_PLAYER_PLAY;

	/**
	 * @en Pause audio
	 */
	@CustomKey("js.audioPlayer.pause")
	public static ResKey JS_AUDIO_PLAYER_PAUSE;

	/**
	 * @en No audio
	 */
	@CustomKey("js.audioPlayer.noAudio")
	public static ResKey JS_AUDIO_PLAYER_NO_AUDIO;

	/**
	 * @en Loading\u2026
	 */
	@CustomKey("js.loading")
	public static ResKey JS_LOADING;

	/**
	 * @en Uploading\u2026
	 */
	@CustomKey("js.uploading")
	public static ResKey JS_UPLOADING;

	/**
	 * @en Connection to the server lost. Reconnecting\u2026
	 */
	@CustomKey("js.connection.reconnecting")
	public static ResKey JS_CONNECTION_RECONNECTING;

	/**
	 * @en This part of the view could not be displayed.
	 */
	@CustomKey("js.child.renderError")
	public static ResKey JS_CHILD_RENDER_ERROR;

	/**
	 * @en Record audio
	 */
	@CustomKey("js.audioRecorder.record")
	public static ResKey JS_AUDIO_RECORDER_RECORD;

	/**
	 * @en Stop recording
	 */
	@CustomKey("js.audioRecorder.stop")
	public static ResKey JS_AUDIO_RECORDER_STOP;

	/**
	 * @en No file
	 */
	@CustomKey("js.download.noFile")
	public static ResKey JS_DOWNLOAD_NO_FILE;

	/**
	 * @en Download {0}
	 */
	@CustomKey("js.download.file")
	public static ResKey JS_DOWNLOAD_FILE;

	/**
	 * @en Downloading\u2026
	 */
	@CustomKey("js.downloading")
	public static ResKey JS_DOWNLOADING;

	/**
	 * @en Clear
	 */
	@CustomKey("js.download.clear")
	public static ResKey JS_DOWNLOAD_CLEAR;

	/**
	 * @en Clear file
	 */
	@CustomKey("js.download.clearFile")
	public static ResKey JS_DOWNLOAD_CLEAR_FILE;

	/**
	 * @en Choose file
	 */
	@CustomKey("js.fileUpload.choose")
	public static ResKey JS_FILE_UPLOAD_CHOOSE;

	/**
	 * @en Add file
	 */
	@CustomKey("js.fileChips.add")
	public static ResKey JS_FILE_CHIPS_ADD;

	/**
	 * @en Remove {0}
	 */
	@CustomKey("js.fileChips.remove")
	public static ResKey JS_FILE_CHIPS_REMOVE;

	/**
	 * @en Upload image
	 */
	@CustomKey("js.imageField.upload")
	public static ResKey JS_IMAGE_FIELD_UPLOAD;

	/**
	 * @en Add image
	 */
	@CustomKey("js.imageField.add")
	public static ResKey JS_IMAGE_FIELD_ADD;

	/**
	 * @en Replace
	 */
	@CustomKey("js.imageField.replaceShown")
	public static ResKey JS_IMAGE_FIELD_REPLACE_SHOWN;

	/**
	 * @en Remove
	 */
	@CustomKey("js.imageField.removeShown")
	public static ResKey JS_IMAGE_FIELD_REMOVE_SHOWN;

	/**
	 * @en Manage images
	 */
	@CustomKey("js.imageField.manage")
	public static ResKey JS_IMAGE_FIELD_MANAGE;

	/**
	 * @en Images ({0})
	 */
	@CustomKey("js.imageField.editorTitle")
	public static ResKey JS_IMAGE_FIELD_EDITOR_TITLE;

	/**
	 * @en Replace {0}
	 */
	@CustomKey("js.imageField.replace")
	public static ResKey JS_IMAGE_FIELD_REPLACE;

	/**
	 * @en Remove {0}
	 */
	@CustomKey("js.imageField.remove")
	public static ResKey JS_IMAGE_FIELD_REMOVE;

	/**
	 * @en Previous image
	 */
	@CustomKey("js.imageField.previous")
	public static ResKey JS_IMAGE_FIELD_PREVIOUS;

	/**
	 * @en Next image
	 */
	@CustomKey("js.imageField.next")
	public static ResKey JS_IMAGE_FIELD_NEXT;

	/**
	 * @en {0} of {1}
	 */
	@CustomKey("js.imageField.counter")
	public static ResKey JS_IMAGE_FIELD_COUNTER;

	/**
	 * @en Show {0} full page
	 */
	@CustomKey("js.imageField.open")
	public static ResKey JS_IMAGE_FIELD_OPEN;

	/**
	 * @en Show {0}
	 */
	@CustomKey("js.imageField.show")
	public static ResKey JS_IMAGE_FIELD_SHOW;

	/**
	 * @en Done
	 */
	@CustomKey("js.imageField.done")
	public static ResKey JS_IMAGE_FIELD_DONE;

	/**
	 * @en Close
	 */
	@CustomKey("js.imageField.close")
	public static ResKey JS_IMAGE_FIELD_CLOSE;

	/**
	 * @en Open camera
	 */
	@CustomKey("js.photoCapture.open")
	public static ResKey JS_PHOTO_CAPTURE_OPEN;

	/**
	 * @en Close camera
	 */
	@CustomKey("js.photoCapture.close")
	public static ResKey JS_PHOTO_CAPTURE_CLOSE;

	/**
	 * @en Capture photo
	 */
	@CustomKey("js.photoCapture.capture")
	public static ResKey JS_PHOTO_CAPTURE_CAPTURE;

	/**
	 * @en Image
	 */
	@CustomKey("js.image.alt")
	public static ResKey JS_IMAGE_ALT;

	/**
	 * @en PDF document
	 */
	@CustomKey("js.pdfViewer.title")
	public static ResKey JS_PDF_VIEWER_TITLE;

	/**
	 * @en HTML document
	 */
	@CustomKey("js.html.document")
	public static ResKey JS_HTML_DOCUMENT;

	/**
	 * @en Print
	 */
	@CustomKey("js.html.print")
	public static ResKey JS_HTML_PRINT;

	/**
	 * @en No document available
	 */
	@CustomKey("js.pdfViewer.noDocument")
	public static ResKey JS_PDF_VIEWER_NO_DOCUMENT;

	/**
	 * @en Camera requires a secure connection (HTTPS).
	 */
	@CustomKey("js.photoCapture.error.insecure")
	public static ResKey JS_PHOTO_CAPTURE_ERROR_INSECURE;

	/**
	 * @en Camera access denied or unavailable.
	 */
	@CustomKey("js.photoCapture.error.denied")
	public static ResKey JS_PHOTO_CAPTURE_ERROR_DENIED;

	/**
	 * @en Mirror camera
	 */
	@CustomKey("js.photoCapture.mirror")
	public static ResKey JS_PHOTO_CAPTURE_MIRROR;

	/**
	 * @en Minimize
	 */
	@CustomKey("js.panel.minimize")
	public static ResKey JS_PANEL_MINIMIZE;

	/**
	 * @en Maximize
	 */
	@CustomKey("js.panel.maximize")
	public static ResKey JS_PANEL_MAXIMIZE;

	/**
	 * @en Restore
	 */
	@CustomKey("js.panel.restore")
	public static ResKey JS_PANEL_RESTORE;

	/**
	 * @en Open in a window of its own
	 */
	@CustomKey("js.panel.popOut")
	public static ResKey JS_PANEL_POP_OUT;

	/**
	 * @en Bring back to the main window
	 */
	@CustomKey("js.panel.dock")
	public static ResKey JS_PANEL_DOCK;

	// -- Split panel client-side i18n keys --

	/**
	 * @en Change the size of the areas
	 */
	@CustomKey("js.splitPanel.handle")
	public static ResKey JS_SPLIT_PANEL_HANDLE;

	// -- Breadcrumb client-side i18n keys --

	/**
	 * @en Breadcrumb
	 */
	@CustomKey("js.breadcrumb.label")
	public static ResKey JS_BREADCRUMB_LABEL;

	// -- Adaptive detail client-side i18n keys --

	/**
	 * @en Back to {0}
	 */
	@CustomKey("js.adaptiveDetail.back")
	public static ResKey JS_ADAPTIVE_DETAIL_BACK;

	// -- Data list client-side i18n keys --

	/**
	 * @en Search
	 */
	@CustomKey("js.dataList.search")
	public static ResKey JS_DATA_LIST_SEARCH;

	/**
	 * @en Nothing to show.
	 */
	@CustomKey("js.dataList.empty")
	public static ResKey JS_DATA_LIST_EMPTY;

	/**
	 * @en No matching entries.
	 */
	@CustomKey("js.dataList.noMatch")
	public static ResKey JS_DATA_LIST_NO_MATCH;

	/**
	 * @en Actions
	 */
	@CustomKey("js.dataList.rowActions")
	public static ResKey JS_DATA_LIST_ROW_ACTIONS;

	// -- Toolbar client-side i18n keys --

	/**
	 * @en Toolbar
	 */
	@CustomKey("js.toolbar.label")
	public static ResKey JS_TOOLBAR_LABEL;

	/**
	 * @en More actions
	 */
	@CustomKey("js.toolbar.overflow")
	public static ResKey JS_TOOLBAR_OVERFLOW;

	// -- Tab strip client-side i18n keys --

	/**
	 * @en Show previous tabs
	 */
	@CustomKey("js.tabs.scrollStart")
	public static ResKey JS_TABS_SCROLL_START;

	/**
	 * @en Show next tabs
	 */
	@CustomKey("js.tabs.scrollEnd")
	public static ResKey JS_TABS_SCROLL_END;

	// -- Dashboard client-side i18n keys --

	/**
	 * @en Hide tile
	 */
	@CustomKey("js.dashboard.hideTile")
	public static ResKey JS_DASHBOARD_HIDE_TILE;

	/**
	 * @en Tile {0}
	 */
	@CustomKey("js.dashboard.tile")
	public static ResKey JS_DASHBOARD_TILE;

	// -- Data grid client-side i18n keys --

	/**
	 * @en Moved to {0}, position {1} of {2}.
	 */
	@CustomKey("js.dataGrid.moved")
	public static ResKey JS_DATA_GRID_MOVED;

	/**
	 * @en Microphone requires a secure connection (HTTPS).
	 */
	@CustomKey("js.audioRecorder.error.insecure")
	public static ResKey JS_AUDIO_RECORDER_ERROR_INSECURE;

	/**
	 * @en Microphone access denied or unavailable.
	 */
	@CustomKey("js.audioRecorder.error.denied")
	public static ResKey JS_AUDIO_RECORDER_ERROR_DENIED;

	/**
	 * @en Invalid number: {0}
	 */
	public static ResKey1 ERROR_INVALID_NUMBER__VALUE;

	/**
	 * @en Invalid date: {0}
	 */
	public static ResKey1 ERROR_INVALID_DATE__VALUE;

	/**
	 * @en Invalid time of day: {0}
	 */
	public static ResKey1 ERROR_INVALID_TIME__VALUE;

	/**
	 * @en Invalid date and time: {0}
	 */
	public static ResKey1 ERROR_INVALID_DATE_TIME__VALUE;

	/**
	 * @en Invalid value: {0}
	 *
	 * @see com.top_logic.layout.react.control.table.ColumnFilterDialog
	 */
	public static ResKey1 ERROR_INVALID_FILTER_VALUE__VALUE;

	/**
	 * @en Invalid web address: {0}
	 */
	public static ResKey1 ERROR_INVALID_URL__VALUE;

	/**
	 * @en The suggestions for the text could not be computed.
	 */
	public static ResKey ERROR_SUGGESTIONS_FAILED;

	// -- Text input client-side i18n keys --

	/**
	 * @en Open in a new tab
	 */
	@CustomKey("js.textInput.open")
	public static ResKey JS_TEXT_INPUT_OPEN;

	/**
	 * @en Clear the input
	 */
	@CustomKey("js.clearButton.label")
	public static ResKey JS_CLEAR_BUTTON_LABEL;

	/**
	 * @en Previous month
	 */
	@CustomKey("js.datePicker.previousMonth")
	public static ResKey JS_DATE_PICKER_PREVIOUS_MONTH;

	/**
	 * @en Next month
	 */
	@CustomKey("js.datePicker.nextMonth")
	public static ResKey JS_DATE_PICKER_NEXT_MONTH;

	/**
	 * @en Time
	 */
	@CustomKey("js.datePicker.time")
	public static ResKey JS_DATE_PICKER_TIME;

	/**
	 * @en Hours
	 */
	@CustomKey("js.datePicker.hours")
	public static ResKey JS_DATE_PICKER_HOURS;

	/**
	 * @en Minutes
	 */
	@CustomKey("js.datePicker.minutes")
	public static ResKey JS_DATE_PICKER_MINUTES;

	/**
	 * @en Seconds
	 */
	@CustomKey("js.datePicker.seconds")
	public static ResKey JS_DATE_PICKER_SECONDS;

	/**
	 * @en AM/PM
	 */
	@CustomKey("js.datePicker.period")
	public static ResKey JS_DATE_PICKER_PERIOD;

	/**
	 * @en Cancel
	 */
	@CustomKey("js.datePicker.cancel")
	public static ResKey JS_DATE_PICKER_CANCEL;

	/**
	 * @en Apply
	 */
	@CustomKey("js.datePicker.apply")
	public static ResKey JS_DATE_PICKER_APPLY;

	/**
	 * @en Choose a date
	 */
	@CustomKey("js.datePicker.chooseDate")
	public static ResKey JS_DATE_PICKER_CHOOSE_DATE;

	/**
	 * @en Choose a time
	 */
	@CustomKey("js.datePicker.chooseTime")
	public static ResKey JS_DATE_PICKER_CHOOSE_TIME;

	/**
	 * @en Choose date and time
	 */
	@CustomKey("js.datePicker.chooseDateTime")
	public static ResKey JS_DATE_PICKER_CHOOSE_DATE_TIME;

	/**
	 * @en Copy to clipboard
	 */
	@CustomKey("js.textInput.copy")
	public static ResKey JS_TEXT_INPUT_COPY;

	/**
	 * @en Powered by
	 */
	@CustomKey("js.loginBackdrop.poweredBy")
	public static ResKey JS_LOGIN_BACKDROP_POWERED_BY;

	/**
	 * @en Copied
	 */
	@CustomKey("js.textInput.copied")
	public static ResKey JS_TEXT_INPUT_COPIED;

	/**
	 * @en Could not copy – select the text and press Ctrl+C
	 */
	@CustomKey("js.textInput.copyFailed")
	public static ResKey JS_TEXT_INPUT_COPY_FAILED;

	// -- Value list client-side i18n keys --

	/**
	 * @en Add a value
	 */
	@CustomKey("js.valueList.add")
	public static ResKey JS_VALUE_LIST_ADD;

	/**
	 * @en Add files
	 */
	@CustomKey("js.valueList.addFiles")
	public static ResKey JS_VALUE_LIST_ADD_FILES;

	/**
	 * @en Remove this value
	 */
	@CustomKey("js.valueList.remove")
	public static ResKey JS_VALUE_LIST_REMOVE;

	/**
	 * @en Move this value
	 */
	@CustomKey("js.valueList.move")
	public static ResKey JS_VALUE_LIST_MOVE;

	// -- Reordering client-side i18n keys --

	/**
	 * @en Move {0}
	 */
	@CustomKey("js.reorder.handle")
	public static ResKey JS_REORDER_HANDLE;

	/**
	 * @en Alt + arrow key moves the entry
	 */
	@CustomKey("js.reorder.hint")
	public static ResKey JS_REORDER_HINT;

	/**
	 * @en {0}, position {1} of {2}
	 */
	@CustomKey("js.reorder.moved")
	public static ResKey JS_REORDER_MOVED;

	/**
	 * @en Position {0} of {1}
	 */
	@CustomKey("js.reorder.position")
	public static ResKey JS_REORDER_POSITION;

	/**
	 * @en Reset to inherited value
	 */
	public static ResKey RESET_TO_INHERITED;

	/**
	 * @en Languages…
	 */
	public static ResKey I18N_EDITOR_OPEN_BUTTON;

	/**
	 * @en Edit languages
	 */
	public static ResKey I18N_EDITOR_TITLE;

	/**
	 * @en Edit translations of "{0}"
	 */
	public static ResKey1 I18N_EDITOR_TITLE__FIELD;

	/**
	 * @en Other language
	 */
	public static ResKey I18N_EDITOR_OTHER_LANGUAGE;

	/**
	 * @en {0} (empty)
	 */
	public static ResKey1 I18N_EDITOR_EMPTY_LANGUAGE__LANG;

	/**
	 * @en Translate from {0}
	 */
	public static ResKey1 I18N_EDITOR_TRANSLATE_FROM__LANG;

	/**
	 * @en Show the full value
	 */
	public static ResKey COMPACT_FIELD_VIEW_BUTTON;

	/**
	 * @en Edit the value
	 */
	public static ResKey COMPACT_FIELD_EDIT_BUTTON;

	/**
	 * @en Edit the value (required)
	 */
	public static ResKey COMPACT_FIELD_EDIT_REQUIRED_BUTTON;

	/**
	 * @en Value
	 */
	public static ResKey COMPACT_FIELD_TITLE;

	/**
	 * @en A value is required.
	 */
	public static ResKey COMPACT_FIELD_ERROR_VALUE_REQUIRED;

	/**
	 * @en Form group collapse toggled.
	 */
	public static ResKey REACT_FORM_GROUP_TOGGLE_COLLAPSE;

	// -- Form field client-side i18n keys --

	/**
	 * @en Help
	 */
	@CustomKey("js.formField.help")
	public static ResKey JS_FORM_FIELD_HELP;

	/**
	 * @en Show error
	 */
	@CustomKey("js.formField.showError")
	public static ResKey JS_FORM_FIELD_SHOW_ERROR;

	/**
	 * @en Show warnings
	 */
	@CustomKey("js.formField.showWarnings")
	public static ResKey JS_FORM_FIELD_SHOW_WARNINGS;

	// -- Tree client-side i18n keys --

	/**
	 * @en Expand
	 */
	@CustomKey("js.treeView.expand")
	public static ResKey JS_TREE_VIEW_EXPAND;

	/**
	 * @en Collapse
	 */
	@CustomKey("js.treeView.collapse")
	public static ResKey JS_TREE_VIEW_COLLAPSE;

	/**
	 * @en Tree
	 */
	@CustomKey("js.tree.label")
	public static ResKey JS_TREE_LABEL;

	/**
	 * @en Loading entries\u2026
	 */
	@CustomKey("js.tree.loading")
	public static ResKey JS_TREE_LOADING;

	/**
	 * @en No entries
	 */
	@CustomKey("js.tree.empty")
	public static ResKey JS_TREE_EMPTY;

	/**
	 * @en No matching entries.
	 */
	@CustomKey("js.tree.noMatch")
	public static ResKey JS_TREE_NO_MATCH;

	// -- Form group client-side i18n keys --

	/**
	 * @en Collapse
	 */
	@CustomKey("js.formGroup.collapse")
	public static ResKey JS_FORM_GROUP_COLLAPSE;

	/**
	 * @en Expand
	 */
	@CustomKey("js.formGroup.expand")
	public static ResKey JS_FORM_GROUP_EXPAND;

	// -- Key names in the display of a keyboard shortcut (bridge/gesture-format.ts) --

	/**
	 * @en Ctrl
	 */
	@CustomKey("js.key.ctrl")
	public static ResKey JS_KEY_CTRL;

	/**
	 * @en Alt
	 */
	@CustomKey("js.key.alt")
	public static ResKey JS_KEY_ALT;

	/**
	 * @en Shift
	 */
	@CustomKey("js.key.shift")
	public static ResKey JS_KEY_SHIFT;

	/**
	 * @en Meta
	 */
	@CustomKey("js.key.meta")
	public static ResKey JS_KEY_META;

	/**
	 * @en Enter
	 */
	@CustomKey("js.key.enter")
	public static ResKey JS_KEY_ENTER;

	/**
	 * @en Esc
	 */
	@CustomKey("js.key.escape")
	public static ResKey JS_KEY_ESCAPE;

	/**
	 * @en Del
	 */
	@CustomKey("js.key.delete")
	public static ResKey JS_KEY_DELETE;

	/**
	 * @en Backspace
	 */
	@CustomKey("js.key.backspace")
	public static ResKey JS_KEY_BACKSPACE;

	/**
	 * @en Ins
	 */
	@CustomKey("js.key.insert")
	public static ResKey JS_KEY_INSERT;

	/**
	 * @en Tab
	 */
	@CustomKey("js.key.tab")
	public static ResKey JS_KEY_TAB;

	/**
	 * @en Space
	 */
	@CustomKey("js.key.space")
	public static ResKey JS_KEY_SPACE;

	/**
	 * @en Up
	 */
	@CustomKey("js.key.arrowUp")
	public static ResKey JS_KEY_ARROW_UP;

	/**
	 * @en Down
	 */
	@CustomKey("js.key.arrowDown")
	public static ResKey JS_KEY_ARROW_DOWN;

	/**
	 * @en Left
	 */
	@CustomKey("js.key.arrowLeft")
	public static ResKey JS_KEY_ARROW_LEFT;

	/**
	 * @en Right
	 */
	@CustomKey("js.key.arrowRight")
	public static ResKey JS_KEY_ARROW_RIGHT;

	/**
	 * @en Page Up
	 */
	@CustomKey("js.key.pageUp")
	public static ResKey JS_KEY_PAGE_UP;

	/**
	 * @en Page Down
	 */
	@CustomKey("js.key.pageDown")
	public static ResKey JS_KEY_PAGE_DOWN;

	/**
	 * @en Home
	 */
	@CustomKey("js.key.home")
	public static ResKey JS_KEY_HOME;

	/**
	 * @en End
	 */
	@CustomKey("js.key.end")
	public static ResKey JS_KEY_END;

	// -- Overview of the keyboard shortcuts (bridge/shortcuts-overview.tsx) --

	/**
	 * @en Keyboard shortcuts
	 */
	@CustomKey("js.shortcuts.title")
	public static ResKey JS_SHORTCUTS_TITLE;

	/**
	 * @en Close
	 */
	@CustomKey("js.shortcuts.close")
	public static ResKey JS_SHORTCUTS_CLOSE;

	/**
	 * @en There are no keyboard shortcuts on this page.
	 */
	@CustomKey("js.shortcuts.none")
	public static ResKey JS_SHORTCUTS_NONE;

	/**
	 * @en Page
	 */
	@CustomKey("js.shortcuts.page")
	public static ResKey JS_SHORTCUTS_PAGE;

	/**
	 * @en Everywhere
	 */
	@CustomKey("js.shortcuts.everywhere")
	public static ResKey JS_SHORTCUTS_EVERYWHERE;

	// -- Names of the keys of a table in the overview of the keyboard shortcuts --

	/**
	 * @en Table
	 */
	@CustomKey("js.table.label")
	public static ResKey JS_TABLE_LABEL;

	/**
	 * @en Previous row
	 */
	@CustomKey("js.table.key.up")
	public static ResKey JS_TABLE_KEY_UP;

	/**
	 * @en Next row
	 */
	@CustomKey("js.table.key.down")
	public static ResKey JS_TABLE_KEY_DOWN;

	/**
	 * @en First row
	 */
	@CustomKey("js.table.key.first")
	public static ResKey JS_TABLE_KEY_FIRST;

	/**
	 * @en Last row
	 */
	@CustomKey("js.table.key.last")
	public static ResKey JS_TABLE_KEY_LAST;

	/**
	 * @en One page up
	 */
	@CustomKey("js.table.key.pageUp")
	public static ResKey JS_TABLE_KEY_PAGE_UP;

	/**
	 * @en One page down
	 */
	@CustomKey("js.table.key.pageDown")
	public static ResKey JS_TABLE_KEY_PAGE_DOWN;

	/**
	 * @en Extend the selection
	 */
	@CustomKey("js.table.key.extend")
	public static ResKey JS_TABLE_KEY_EXTEND;

	/**
	 * @en Move without selecting
	 */
	@CustomKey("js.table.key.cursor")
	public static ResKey JS_TABLE_KEY_CURSOR;

	/**
	 * @en Select or deselect the row
	 */
	@CustomKey("js.table.key.toggle")
	public static ResKey JS_TABLE_KEY_TOGGLE;

	/**
	 * @en Open the row
	 */
	@CustomKey("js.table.key.open")
	public static ResKey JS_TABLE_KEY_OPEN;

	/**
	 * @en Move the row
	 */
	@CustomKey("js.table.key.moveRow")
	public static ResKey JS_TABLE_KEY_MOVE_ROW;

	// -- Table client-side i18n keys --

	/**
	 * @en Select all rows
	 */
	@CustomKey("js.table.selectAll")
	public static ResKey JS_TABLE_SELECT_ALL;

	/**
	 * @en Select this row
	 */
	@CustomKey("js.table.selectRow")
	public static ResKey JS_TABLE_SELECT_ROW;

	/**
	 * @en No entries
	 */
	@CustomKey("js.table.empty")
	public static ResKey JS_TABLE_EMPTY;

	/**
	 * @en Rows of the table
	 */
	@CustomKey("js.table.rows")
	public static ResKey JS_TABLE_ROWS;

	/**
	 * @en Freeze up to here
	 */
	@CustomKey("js.table.freezeUpTo")
	public static ResKey JS_TABLE_FREEZE_UP_TO;

	/**
	 * @en Unfreeze all
	 */
	@CustomKey("js.table.unfreezeAll")
	public static ResKey JS_TABLE_UNFREEZE_ALL;

	/**
	 * @en Drag to choose the columns that stay in place while scrolling
	 */
	@CustomKey("js.table.freezeSplitter")
	public static ResKey JS_TABLE_FREEZE_SPLITTER;

	/**
	 * @en Change the width of {0}
	 */
	@CustomKey("js.table.columnWidth")
	public static ResKey JS_TABLE_COLUMN_WIDTH;

	/**
	 * @en Filter
	 */
	@CustomKey("js.table.filter")
	public static ResKey JS_TABLE_FILTER;

	/**
	 * @en Filter (active)
	 */
	@CustomKey("js.table.filterActive")
	public static ResKey JS_TABLE_FILTER_ACTIVE;

	/**
	 * @en Reset
	 */
	@CustomKey("js.table.clear")
	public static ResKey JS_TABLE_CLEAR;

	/**
	 * @en Columns
	 */
	@CustomKey("js.table.columns")
	public static ResKey JS_TABLE_COLUMNS;

	/**
	 * @en Reset columns
	 */
	@CustomKey("js.table.columnsReset")
	public static ResKey JS_TABLE_COLUMNS_RESET;

	/**
	 * @en Find column
	 */
	@CustomKey("js.table.columnSearch")
	public static ResKey JS_TABLE_COLUMN_SEARCH;

	/**
	 * @en Show {0}
	 */
	@CustomKey("js.table.columnShow")
	public static ResKey JS_TABLE_COLUMN_SHOW;

	/**
	 * @en Hide {0}
	 */
	@CustomKey("js.table.columnHide")
	public static ResKey JS_TABLE_COLUMN_HIDE;

	/**
	 * @en Freeze {0}
	 */
	@CustomKey("js.table.columnLock")
	public static ResKey JS_TABLE_COLUMN_LOCK;

	/**
	 * @en Unfreeze {0}
	 */
	@CustomKey("js.table.columnUnlock")
	public static ResKey JS_TABLE_COLUMN_UNLOCK;

	/**
	 * @en Show and freeze {0}
	 */
	@CustomKey("js.table.columnShowLock")
	public static ResKey JS_TABLE_COLUMN_SHOW_LOCK;

	/**
	 * @en Hide and unfreeze {0}
	 */
	@CustomKey("js.table.columnHideUnlock")
	public static ResKey JS_TABLE_COLUMN_HIDE_UNLOCK;

	/**
	 * @en Show
	 */
	@CustomKey("js.table.columnShowShort")
	public static ResKey JS_TABLE_COLUMN_SHOW_SHORT;

	/**
	 * @en Hide
	 */
	@CustomKey("js.table.columnHideShort")
	public static ResKey JS_TABLE_COLUMN_HIDE_SHORT;

	/**
	 * @en Freeze
	 */
	@CustomKey("js.table.columnLockShort")
	public static ResKey JS_TABLE_COLUMN_LOCK_SHORT;

	/**
	 * @en Unfreeze
	 */
	@CustomKey("js.table.columnUnlockShort")
	public static ResKey JS_TABLE_COLUMN_UNLOCK_SHORT;

	/**
	 * @en Frozen
	 */
	@CustomKey("js.table.columnsLocked")
	public static ResKey JS_TABLE_COLUMNS_LOCKED;

	/**
	 * @en Movable
	 */
	@CustomKey("js.table.columnsMovable")
	public static ResKey JS_TABLE_COLUMNS_MOVABLE;

	/**
	 * @en Hidden
	 */
	@CustomKey("js.table.columnsHidden")
	public static ResKey JS_TABLE_COLUMNS_HIDDEN;

	/**
	 * @en Drag here to freeze
	 */
	@CustomKey("js.table.columnDropLocked")
	public static ResKey JS_TABLE_COLUMN_DROP_LOCKED;

	/**
	 * @en Drag here to unfreeze
	 */
	@CustomKey("js.table.columnDropMovable")
	public static ResKey JS_TABLE_COLUMN_DROP_MOVABLE;

	/**
	 * @en Drag here to hide
	 */
	@CustomKey("js.table.columnDropHidden")
	public static ResKey JS_TABLE_COLUMN_DROP_HIDDEN;

	/**
	 * @en {0}, frozen, position {1} of {2}
	 */
	@CustomKey("js.table.columnMovedLocked")
	public static ResKey JS_TABLE_COLUMN_MOVED_LOCKED;

	/**
	 * @en {0}, movable, position {1} of {2}
	 */
	@CustomKey("js.table.columnMovedMovable")
	public static ResKey JS_TABLE_COLUMN_MOVED_MOVABLE;

	/**
	 * @en {0}, hidden
	 */
	@CustomKey("js.table.columnMovedHidden")
	public static ResKey JS_TABLE_COLUMN_MOVED_HIDDEN;

	/**
	 * @en At least one column stays visible
	 */
	@CustomKey("js.table.columnLastVisible")
	public static ResKey JS_TABLE_COLUMN_LAST_VISIBLE;

	/**
	 * @en Group by this column
	 */
	@CustomKey("js.table.groupBy")
	public static ResKey JS_TABLE_GROUP_BY;

	/**
	 * @en Additionally group by this column
	 */
	@CustomKey("js.table.groupByAlso")
	public static ResKey JS_TABLE_GROUP_BY_ALSO;

	/**
	 * @en Remove grouping
	 */
	@CustomKey("js.table.ungroup")
	public static ResKey JS_TABLE_UNGROUP;

	/**
	 * @en Remove grouping by this column
	 */
	@CustomKey("js.table.ungroupColumn")
	public static ResKey JS_TABLE_UNGROUP_COLUMN;

	/**
	 * @en Remove sorting by this column
	 */
	@CustomKey("js.table.unsortColumn")
	public static ResKey JS_TABLE_UNSORT_COLUMN;

	/**
	 * @en The rows are grouped by this column
	 */
	@CustomKey("js.table.grouped")
	public static ResKey JS_TABLE_GROUPED;

	/**
	 * @en The rows are grouped by this column, level {0}
	 */
	@CustomKey("js.table.groupedLevel")
	public static ResKey JS_TABLE_GROUPED_LEVEL;

	/**
	 * @en Grouping level
	 */
	@CustomKey("js.table.groupLevel")
	public static ResKey JS_TABLE_GROUP_LEVEL;

	/**
	 * @en Sort priority
	 */
	@CustomKey("js.table.sortPriority")
	public static ResKey JS_TABLE_SORT_PRIORITY;

	/**
	 * @en Fit width to content
	 */
	@CustomKey("js.table.fitColumn")
	public static ResKey JS_TABLE_FIT_COLUMN;

	/**
	 * @en Search
	 */
	@CustomKey("js.table.search")
	public static ResKey JS_TABLE_SEARCH;

	/**
	 * @en Search the displayed columns
	 */
	@CustomKey("js.table.searchHint")
	public static ResKey JS_TABLE_SEARCH_HINT;

	/**
	 * @en Filter by
	 *
	 * @see com.top_logic.layout.react.control.table.ColumnFilterDialog
	 */
	public static ResKey FILTER_KIND;

	/**
	 * @en {0} (not available)
	 *
	 * @see com.top_logic.layout.react.control.table.ColumnFilterDialog
	 */
	public static ResKey1 FILTER_KIND_NOT_AVAILABLE__KIND;

	/**
	 * @en This kind of filter is not offered for the values the column currently holds. The column
	 *     stays filtered by it until you choose another kind or reset the filter.
	 *
	 * @see com.top_logic.layout.react.control.table.ColumnFilterDialog
	 */
	public static ResKey FILTER_KIND_NOT_AVAILABLE_NOTICE;

	/**
	 * @en {0} – show all rows again
	 */
	@CustomKey("js.table.clearPreset")
	public static ResKey JS_TABLE_CLEAR_PRESET;

	/**
	 * @en Save this filter
	 */
	@CustomKey("js.table.saveFilter")
	public static ResKey JS_TABLE_SAVE_FILTER;

	/**
	 * @en Filter name
	 */
	@CustomKey("js.table.filterName")
	public static ResKey JS_TABLE_FILTER_NAME;

	/**
	 * @en Delete this filter
	 */
	@CustomKey("js.table.deleteFilter")
	public static ResKey JS_TABLE_DELETE_FILTER;

	/**
	 * @en + {0} more
	 */
	@CustomKey("js.table.morePresets")
	public static ResKey JS_TABLE_MORE_PRESETS;

	/**
	 * @en Do not save
	 */
	@CustomKey("js.table.cancelSave")
	public static ResKey JS_TABLE_CANCEL_SAVE;

	/**
	 * @en Transfer the value to the selected rows ({0})
	 */
	@CustomKey("js.table.transferValue")
	public static ResKey JS_TABLE_TRANSFER_VALUE;

	/**
	 * @en Select the rows to transfer the value to
	 */
	@CustomKey("js.table.transferNoTargets")
	public static ResKey JS_TABLE_TRANSFER_NO_TARGETS;

	/**
	 * @en {0,choice,0#No rows|1#1 row|2#{0} rows}
	 */
	public static ResKey1 TABLE_ROW_COUNT__COUNT;

	/**
	 * @en {0} of {1,choice,0#0 rows|1#1 row|2#{1} rows}
	 */
	public static ResKey2 TABLE_ROW_COUNT_FILTERED__MATCHING_TOTAL;

	/**
	 * @en {0} selected
	 */
	public static ResKey1 TABLE_ROW_COUNT_SELECTED__COUNT;

	/**
	 * @en {0} selected, {1} of them filtered out
	 */
	public static ResKey2 TABLE_ROW_COUNT_SELECTED_FILTERED__COUNT_FILTERED;

	/**
	 * @en Filter: {0}
	 */
	public static ResKey1 TABLE_FILTER_PRESET__NAME;

	/**
	 * @en {0,choice,1#1 filter active|2#{0} filters active}
	 */
	public static ResKey1 TABLE_FILTERS_ACTIVE__COUNT;

	/**
	 * @en Selection changed.
	 */
	public static ResKey REACT_DROPDOWN_SELECT_VALUE_CHANGED;

	// -- Dropdown select client-side i18n keys --

	/**
	 * @en Select\u2026
	 */
	@CustomKey("js.dropdownSelect.empty")
	public static ResKey JS_DROPDOWN_SELECT_EMPTY;

	/**
	 * @en Nothing found
	 */
	@CustomKey("js.dropdownSelect.nothingFound")
	public static ResKey JS_DROPDOWN_SELECT_NOTHING_FOUND;

	/**
	 * @en Filter\u2026
	 */
	@CustomKey("js.dropdownSelect.filterPlaceholder")
	public static ResKey JS_DROPDOWN_SELECT_FILTER_PLACEHOLDER;

	/**
	 * @en Filter options
	 */
	@CustomKey("js.dropdownSelect.filterLabel")
	public static ResKey JS_DROPDOWN_SELECT_FILTER_LABEL;

	/**
	 * @en Remove {0}
	 */
	@CustomKey("js.dropdownSelect.removeChip")
	public static ResKey JS_DROPDOWN_SELECT_REMOVE_CHIP;

	/**
	 * @en Clear selection
	 */
	@CustomKey("js.dropdownSelect.clear")
	public static ResKey JS_DROPDOWN_SELECT_CLEAR;

	/**
	 * @en Loading\u2026
	 */
	@CustomKey("js.dropdownSelect.loading")
	public static ResKey JS_DROPDOWN_SELECT_LOADING;

	/**
	 * @en Failed to load options. Retry
	 */
	@CustomKey("js.dropdownSelect.error")
	public static ResKey JS_DROPDOWN_SELECT_ERROR;

	/**
	 * @en Use "{0}"
	 */
	@CustomKey("js.dropdownSelect.useText")
	public static ResKey JS_DROPDOWN_SELECT_USE_TEXT;

	/**
	 * @en {0} marked
	 */
	@CustomKey("js.dropdownSelect.marked")
	public static ResKey JS_DROPDOWN_SELECT_MARKED;

	// -- Color input client-side i18n keys --

	/**
	 * @en Color Palette
	 */
	@CustomKey("js.colorInput.paletteTab")
	public static ResKey JS_COLOR_INPUT_PALETTE_TAB;

	/**
	 * @en Color Mixer
	 */
	@CustomKey("js.colorInput.mixerTab")
	public static ResKey JS_COLOR_INPUT_MIXER_TAB;

	/**
	 * @en Current
	 */
	@CustomKey("js.colorInput.current")
	public static ResKey JS_COLOR_INPUT_CURRENT;

	/**
	 * @en New
	 */
	@CustomKey("js.colorInput.new")
	public static ResKey JS_COLOR_INPUT_NEW;

	/**
	 * @en Red
	 */
	@CustomKey("js.colorInput.red")
	public static ResKey JS_COLOR_INPUT_RED;

	/**
	 * @en Green
	 */
	@CustomKey("js.colorInput.green")
	public static ResKey JS_COLOR_INPUT_GREEN;

	/**
	 * @en Blue
	 */
	@CustomKey("js.colorInput.blue")
	public static ResKey JS_COLOR_INPUT_BLUE;

	/**
	 * @en Hex
	 */
	@CustomKey("js.colorInput.hex")
	public static ResKey JS_COLOR_INPUT_HEX;

	/**
	 * @en Reset
	 */
	@CustomKey("js.colorInput.reset")
	public static ResKey JS_COLOR_INPUT_RESET;

	/**
	 * @en Cancel
	 */
	@CustomKey("js.colorInput.cancel")
	public static ResKey JS_COLOR_INPUT_CANCEL;

	/**
	 * @en No color
	 */
	@CustomKey("js.colorInput.noColor")
	public static ResKey JS_COLOR_INPUT_NO_COLOR;

	/**
	 * @en OK
	 */
	@CustomKey("js.colorInput.ok")
	public static ResKey JS_COLOR_INPUT_OK;

	/**
	 * @en Choose color
	 */
	@CustomKey("js.colorInput.chooseColor")
	public static ResKey JS_COLOR_INPUT_CHOOSE_COLOR;

	/**
	 * @en Clear
	 */
	@CustomKey("js.colorInput.clear")
	public static ResKey JS_COLOR_INPUT_CLEAR;

	/**
	 * @en Colors
	 */
	@CustomKey("js.colorInput.colors")
	public static ResKey JS_COLOR_INPUT_COLORS;

	/**
	 * @en Saturation and brightness
	 */
	@CustomKey("js.colorInput.saturationBrightness")
	public static ResKey JS_COLOR_INPUT_SATURATION_BRIGHTNESS;

	/**
	 * @en Saturation {0} %, brightness {1} %
	 */
	@CustomKey("js.colorInput.saturationBrightnessValue")
	public static ResKey JS_COLOR_INPUT_SATURATION_BRIGHTNESS_VALUE;

	/**
	 * @en Hue
	 */
	@CustomKey("js.colorInput.hue")
	public static ResKey JS_COLOR_INPUT_HUE;

	/**
	 * @en Simple
	 */
	@CustomKey("js.iconSelect.simpleTab")
	public static ResKey JS_ICON_SELECT_SIMPLE_TAB;

	/**
	 * @en Advanced
	 */
	@CustomKey("js.iconSelect.advancedTab")
	public static ResKey JS_ICON_SELECT_ADVANCED_TAB;

	/**
	 * @en Filter icons\u2026
	 */
	@CustomKey("js.iconSelect.filterPlaceholder")
	public static ResKey JS_ICON_SELECT_FILTER_PLACEHOLDER;

	/**
	 * @en No icons found
	 */
	@CustomKey("js.iconSelect.noResults")
	public static ResKey JS_ICON_SELECT_NO_RESULTS;

	/**
	 * @en Loading\u2026
	 */
	@CustomKey("js.iconSelect.loading")
	public static ResKey JS_ICON_SELECT_LOADING;

	/**
	 * @en The icons could not be loaded.
	 */
	@CustomKey("js.iconSelect.loadError")
	public static ResKey JS_ICON_SELECT_LOAD_ERROR;

	/**
	 * @en Class
	 */
	@CustomKey("js.iconSelect.classLabel")
	public static ResKey JS_ICON_SELECT_CLASS_LABEL;

	/**
	 * @en Preview
	 */
	@CustomKey("js.iconSelect.previewLabel")
	public static ResKey JS_ICON_SELECT_PREVIEW_LABEL;

	/**
	 * @en Cancel
	 */
	@CustomKey("js.iconSelect.cancel")
	public static ResKey JS_ICON_SELECT_CANCEL;

	/**
	 * @en OK
	 */
	@CustomKey("js.iconSelect.ok")
	public static ResKey JS_ICON_SELECT_OK;

	/**
	 * @en Clear icon
	 */
	@CustomKey("js.iconSelect.clear")
	public static ResKey JS_ICON_SELECT_CLEAR;

	/**
	 * @en Clear filter
	 */
	@CustomKey("js.iconSelect.clearFilter")
	public static ResKey JS_ICON_SELECT_CLEAR_FILTER;

	/**
	 * @en Choose icon
	 */
	@CustomKey("js.iconSelect.chooseIcon")
	public static ResKey JS_ICON_SELECT_CHOOSE_ICON;

	/**
	 * @en Icons
	 */
	@CustomKey("js.iconSelect.icons")
	public static ResKey JS_ICON_SELECT_ICONS;

	/**
	 * @en Load again
	 */
	@CustomKey("js.iconSelect.retry")
	public static ResKey JS_ICON_SELECT_RETRY;

	/**
	 * @en No icon
	 */
	@CustomKey("js.iconSelect.noIcon")
	public static ResKey JS_ICON_SELECT_NO_ICON;

	// -- Alert client-side i18n keys --

	/**
	 * @en Dismiss
	 */
	@CustomKey("js.alert.dismiss")
	public static ResKey JS_ALERT_DISMISS;

	// -- Snackbar client-side i18n keys --

	/**
	 * @en Dismiss
	 */
	@CustomKey("js.snackbar.dismiss")
	public static ResKey JS_SNACKBAR_DISMISS;

	/**
	 * @en Message
	 */
	@CustomKey("js.snackbar.message")
	public static ResKey JS_SNACKBAR_MESSAGE;

	// -- Wizard client-side i18n keys --

	/**
	 * @en Steps
	 */
	@CustomKey("js.wizard.steps")
	public static ResKey JS_WIZARD_STEPS;

	// -- Window client-side i18n keys --

	/**
	 * @en Close
	 */
	@CustomKey("js.window.close")
	public static ResKey JS_WINDOW_CLOSE;

	/**
	 * @en Maximize
	 */
	@CustomKey("js.window.maximize")
	public static ResKey JS_WINDOW_MAXIMIZE;

	/**
	 * @en Restore
	 */
	@CustomKey("js.window.restore")
	public static ResKey JS_WINDOW_RESTORE;

	/**
	 * @en The field accepts only a value chosen from its options, no text of your own.
	 */
	public static ResKey ERROR_NO_FREE_ENTRY;

	/**
	 * @en The dragged objects cannot be dropped here.
	 */
	public static ResKey ERROR_DROP_NOT_ACCEPTED;

	/**
	 * @en The object has been deleted in the meantime.
	 *
	 * @see com.top_logic.layout.react.control.overlay.ContextMenuTarget#isDeleted()
	 * @see com.top_logic.layout.react.control.dnd.DropSupport
	 */
	public static ResKey ERROR_OBJECT_DELETED_MEANWHILE;

	/**
	 * @en Cannot drop: the dragged objects include one that cannot be dragged.
	 */
	public static ResKey ERROR_DROP_NOT_DRAGGABLE;

	/**
	 * @en Files cannot be dropped here.
	 */
	public static ResKey ERROR_FILE_DROP_NOT_ACCEPTED;

	/**
	 * @en Only files of the following types are accepted here: {0}
	 */
	public static ResKey1 ERROR_FILE_TYPE_NOT_ACCEPTED__TYPES;

	/**
	 * @en Upload of "{0}" failed.
	 */
	public static ResKey1 ERROR_UPLOAD_FAILED__FILE;

	/**
	 * @en {0} uploads failed.
	 */
	public static ResKey1 ERROR_UPLOADS_FAILED__COUNT;

	/**
	 * @en Only a single file can be uploaded here, but {0} files were selected.
	 */
	public static ResKey1 ERROR_SINGLE_FILE_EXPECTED__COUNT;

	/**
	 * @en Assertion at ''{0}'' failed: mismatching state keys {1}
	 */
	public static ResKey2 ERROR_ASSERTION_FAILED__ADDRESS_KEYS;

	/**
	 * @en The element at ''{1}'' offers no command ''{0}''.
	 */
	public static ResKey2 ERROR_UNKNOWN_COMMAND__COMMAND_ADDRESS;

	/**
	 * @en The object is not displayed: {0}
	 */
	public static ResKey1 ERROR_OBJECT_NOT_DISPLAYED__KEY;

	/**
	 * @en The field cannot be edited.
	 */
	public static ResKey ERROR_FIELD_NOT_EDITABLE;

	// -- Calendar client-side i18n keys --

	/**
	 * @en Today
	 */
	@CustomKey("js.calendar.today")
	public static ResKey JS_CALENDAR_TODAY;

	/**
	 * @en Previous
	 */
	@CustomKey("js.calendar.previous")
	public static ResKey JS_CALENDAR_PREVIOUS;

	/**
	 * @en Next
	 */
	@CustomKey("js.calendar.next")
	public static ResKey JS_CALENDAR_NEXT;

	/**
	 * @en Day
	 */
	@CustomKey("js.calendar.day")
	public static ResKey JS_CALENDAR_DAY;

	/**
	 * @en Work week
	 */
	@CustomKey("js.calendar.workWeek")
	public static ResKey JS_CALENDAR_WORK_WEEK;

	/**
	 * @en Week
	 */
	@CustomKey("js.calendar.week")
	public static ResKey JS_CALENDAR_WEEK;

	/**
	 * @en Month
	 */
	@CustomKey("js.calendar.month")
	public static ResKey JS_CALENDAR_MONTH;

	/**
	 * @en Year
	 */
	@CustomKey("js.calendar.year")
	public static ResKey JS_CALENDAR_YEAR;

	/**
	 * @en All day
	 */
	@CustomKey("js.calendar.allDay")
	public static ResKey JS_CALENDAR_ALL_DAY;

	/**
	 * @en New event
	 */
	@CustomKey("js.calendar.newEvent")
	public static ResKey JS_CALENDAR_NEW_EVENT;

	/**
	 * @en Event title
	 */
	@CustomKey("js.calendar.newEventTitle")
	public static ResKey JS_CALENDAR_NEW_EVENT_TITLE;

	/**
	 * @en more
	 */
	@CustomKey("js.calendar.more")
	public static ResKey JS_CALENDAR_MORE;

	/**
	 * @en Calendar
	 */
	@CustomKey("js.calendar.toolbar")
	public static ResKey JS_CALENDAR_TOOLBAR;

	/**
	 * @en View
	 */
	@CustomKey("js.calendar.view")
	public static ResKey JS_CALENDAR_VIEW;

	/**
	 * @en Events
	 */
	@CustomKey("js.calendar.events")
	public static ResKey JS_CALENDAR_EVENTS;

	// -- Job status client-side i18n keys --

	/**
	 * @en Running
	 */
	@CustomKey("js.jobStatus.running")
	public static ResKey JS_JOB_STATUS_RUNNING;

	/**
	 * @en Completed
	 */
	@CustomKey("js.jobStatus.completed")
	public static ResKey JS_JOB_STATUS_COMPLETED;

	/**
	 * @en Failed
	 */
	@CustomKey("js.jobStatus.failed")
	public static ResKey JS_JOB_STATUS_FAILED;

	/**
	 * @en Cancelled
	 */
	@CustomKey("js.jobStatus.cancelled")
	public static ResKey JS_JOB_STATUS_CANCELLED;

	/**
	 * @en Elapsed time
	 */
	@CustomKey("js.jobStatus.elapsed")
	public static ResKey JS_JOB_STATUS_ELAPSED;

	/**
	 * @en Cancel
	 */
	@CustomKey("js.jobStatus.cancel")
	public static ResKey JS_JOB_STATUS_CANCEL;

	/**
	 * @en Close
	 */
	@CustomKey("js.jobStatus.close")
	public static ResKey JS_JOB_STATUS_CLOSE;

	/**
	 * @en Step: {0}
	 */
	@CustomKey("js.jobStatus.currentStep")
	public static ResKey JS_JOB_STATUS_CURRENT_STEP;

	/**
	 * @en Steps
	 */
	@CustomKey("js.jobStatus.steps")
	public static ResKey JS_JOB_STATUS_STEPS;

	/**
	 * @en {0} – {1}
	 *
	 * @see com.top_logic.layout.react.routing.RouteManager#currentTitle()
	 */
	public static ResKey2 PAGE_TITLE__LABEL_APP;

	/**
	 * @en The browser did not open a new window for the address. Open it from here:
	 *
	 * @see com.top_logic.layout.react.servlet.SSEUpdateQueue#offerRefusedUrl(String)
	 */
	public static ResKey NOTICE_OPEN_URL_REFUSED;

	/**
	 * @en Copied to the clipboard.
	 *
	 * @see com.top_logic.layout.react.servlet.SSEUpdateQueue#handleCopyOutcome(String, boolean)
	 */
	public static ResKey NOTICE_TEXT_COPIED;

	/**
	 * @en Copy to clipboard
	 *
	 * @see com.top_logic.layout.react.servlet.SSEUpdateQueue#handleCopyOutcome(String, boolean)
	 */
	public static ResKey COPY_TEXT_REFUSED_TITLE;

	/**
	 * @en The browser did not copy the text to the clipboard. Copy it with the button next to it:
	 *
	 * @see com.top_logic.layout.react.servlet.SSEUpdateQueue#handleCopyOutcome(String, boolean)
	 */
	public static ResKey COPY_TEXT_REFUSED_MESSAGE;

	/**
	 * @en This command asks for files, which only a user can choose in the browser.
	 *
	 * @see com.top_logic.layout.react.control.upload.FileRequest
	 */
	public static ResKey ERROR_FILE_REQUEST_WITHOUT_USER;

	/**
	 * @en The browser did not open the file chooser. Please run the command again.
	 *
	 * @see com.top_logic.layout.react.control.upload.FileRequest#ARG_BLOCKED
	 */
	public static ResKey ERROR_FILE_CHOOSER_BLOCKED;

	static {
		initConstants(I18NConstants.class);
	}

}
