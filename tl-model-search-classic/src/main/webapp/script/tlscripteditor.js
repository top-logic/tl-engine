services.tlscript = {

	/**
	 * Enables a custom live auto completion, i.e. opens a popup with suggestions,
	 * if the line prefix matches the given regular expression.
	 */
	enableCustomEditorAutoComplete: function(editorID, regex) {
		var editor = ace.edit(editorID);
		
		/**
		 * Register a callback which is invoked after every command, especially after every
		 * single character is entered in the editors input field.
		 */
		editor.commands.on('afterExec', function(event) {
			var command = event.command.name;
			if (command === "startAutocomplete" || command === "Backspace") {
				// "Backspace" is the command of the open suggestion list. It executes "backspace", which
				// has requested the suggestions for the shorter text.
				return;
			}
			
			if ((command === "backspace" || command === "insertstring") && regex.test(getLinePrefix(event.editor))) {
				// Executes an internal auto completion.
				event.editor.execCommand('startAutocomplete');
			} else {
				cancelPendingCompletion(event.editor);
			}
		});
		
		editor.container.addEventListener("keydown", function(event) {
			if (event.key === "Escape") {
				cancelPendingCompletion(editor);
			}
		}, true);
		
		// Disable standard live auto completion after every single character by default.
		editor.setOptions({
			enableLiveAutocompletion: false
		});
		
		/**
		 * Gives up a completion whose suggestions have not arrived yet. Otherwise, the editor would
		 * request them again for the text the user has moved on to, and offer all functions there.
		 */
		function cancelPendingCompletion(editor) {
			var completer = editor.completer;
			if (completer && completer.activated && !(completer.popup && completer.popup.isOpen)) {
				completer.detach();
			}
		}
		
		/**
		 * Returns the line up to the current cursor position.
		 */
		function getLinePrefix(editor) {
			const pos = editor.getCursorPosition();
			const line = editor.session.getLine(pos.row);
			
			return line.slice(0, pos.column);
		};
		
	}	

}