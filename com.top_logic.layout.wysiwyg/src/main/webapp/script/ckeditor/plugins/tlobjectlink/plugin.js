CKEDITOR.plugins.add('tlobjectlink', {
	requires: 'widget',
	icons: 'tlobjectlink',
	init: function(editor) {
		editor.addCommand('tlobjectlink', {
			exec: function(editor) {
				var name = editor.name;
				var id = name.substring(0, name.indexOf("-content"));
				var bookmarks = editor.getSelection().createBookmarks();
				editor.element.setCustomData('bookmarks', bookmarks);
				
				services.ajax.execute('dispatchControlCommand', {controlCommand: 'createTLObjectLink', controlID: id});
			}
		});
		
		// Add shortcut with ALT+SHIFT+T
		editor.setKeystroke( CKEDITOR.ALT + CKEDITOR.SHIFT + 84, 'tlobjectlink' );
		
		editor.ui.addButton('TLObjectLink', {
			label: 'TL Object Link',
			command: 'tlobjectlink',
			toolbar: 'link'
		});

		// The placeholder of an object link whose object the reader may not see, as the server
		// sends it: <span data-masked="token">*****</span>. It stands for the link as a whole: it is
		// deleted as a whole and its text cannot be edited. It is written back unchanged, so that
		// the server finds the link by its token; where the placeholder is gone, the link is gone.
		editor.widgets.add('maskedobjectlink', {
			inline: true,
			allowedContent: 'span[!data-masked]',
			requiredContent: 'span[data-masked]',
			upcast: function(element) {
				return element.name == 'span' && element.attributes['data-masked'] !== undefined;
			}
		});

		// The content filter takes the allowed content of a widget only from a button of the
		// widget, and this widget has none. Without this rule, the filter drops the token before
		// the widget reads the placeholder, and saving deletes the link. The rule also applies
		// when an application gives its own allowedContent.
		editor.filter.allow('span[!data-masked]', 'maskedobjectlink', true);
	}
});