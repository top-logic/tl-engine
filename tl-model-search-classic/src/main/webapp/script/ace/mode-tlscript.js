ace.define('ace/mode/tlscript', function(require, exports, module) {
	var langTools = require('../ext/language_tools');
	
	// Completer object for TL-Script.
	var tlScriptCompleter = {
			
			/**
			 * Invoked if the identifier regular expression below is matched.
			 */
			getCompletions: function(editor, session, pos, prefix, callback) {
				if (editor.session.$modeId != "ace/mode/tlscript") {
					// Not a TL-Script editor.
					return;
				}
				services.tlscriptsearch.startRequest(editor, callback);
				services.tlscriptsearch.enableHelpLinks(editor);
				
				var controlID = services.tlscriptsearch.controlID(editor);
				
				var line = session.getLine(pos.row);
				var prefixLine = line.substring(0, pos.column);

				var textToCursor = services.tlscriptsearch.textToCursor(editor);

				// Delegates the computation of suggestions to the server.
				services.ajax.execute('dispatchControlCommand', {controlCommand: 'tlScriptAutoCompletion', controlID: controlID, prefix: prefix, line: prefixLine, textToCursor: textToCursor });
			},
			
			/**
			 * Regular expression for an identifier deciding if completions should be computed and shown.
			 */
			identifierRegexps: [
				/[a-zA-Z0-9_$]+/
			]
	};
	
	// Set the custom completer and removes all default completers.
	langTools.setCompleters([tlScriptCompleter]);
	
	var oop = require("ace/lib/oop");
	
	// Basic ACE mode.
	var TextMode = require("ace/mode/text").Mode;
	var TLScriptHighlightRules = require("ace/mode/tlscript_highlight_rules").TLScriptHighlightRules;
	
	// Create a ACE mode with the given highlighting rules.
	var Mode = function() {
		this.HighlightRules = TLScriptHighlightRules
	};
	
	// Realizes a javascript inheritance.
	oop.inherits(Mode, TextMode);
	
	// Makes it visible to the caller.
	exports.Mode = Mode;
});

/**
 * ACE Module for TL-Script syntax highlighting.
 */
ace.define('ace/mode/tlscript_highlight_rules', function(require, exports, module) {
	var oop = require("ace/lib/oop");
	
	// Basic text highlighting rules.
	var TextHighlightRules = require("ace/mode/text_highlight_rules").TextHighlightRules;
	
	// Identifier regular expression, i.e. begins with a raw character followed by any alphanumeric character.
	var identifierRegEx = "[a-zA-Z][a-zA-Z0-9]*";
	
	/** 
	 * TL-Script specific highlighting rules.
	 * 
	 * The names of the JSON object this.$rules defining modes. For instance: "start", "function", etc.
	 * "start" is the entry point for the syntax highlighting.
	 * 
	 * Then it tries to match tokens with the given regular expressions defined in the current mode, from top to bottom,
	 * as long as the mode does not change. 
	 * 
	 * The next keyword switches the mode.
	 * The push and pop keyword work together. The push keyword "switches" the mode but caches the mode that can be recovered
	 * by another mode with the switch to pop.
	 * 
	 * The token keyword identifies the matched text by the given regular expression with a highlighting class.
	 * All elements in a specific highlighting class are colored the same.
	 */
	var TLScriptHighlightRules = function() {
		this.$rules = {
			"start": [
				{
					include: "comment"
				},
				{
					include: "number"
				},
				{
					include: "function"
				},
				{
					include: "core"
				}
			],
			"core": [
				{
					// Space
					token: "text",
					regex: "\\s+|^$"
				},
				{
					token: "constant.language.boolean",
					regex: "true|false"
				}, 
				{
					token: "constant.language",
					regex: "null"
				},
				{
					// Resource key
					// #"my.res.key"
					// #'my.res.key'
					token: "support.variable",
					regex: /#(?:(?:"[\w\.]+")|(?:'[\w\.]+'))/
				}, 
				{
					// Literale Resourcen
					// #("Ein Text"@de, "Some text"@en, "Un texto"@es)
					// #('Ein Text'@de, 'Some text'@en, 'Un texto'@es)
					token: "support.variable",
					regex: /#\((?:(?:(?:"\w[\w\.\s]*")|(?:'\w[\w\.\s]*'))\@\w+)(?:\s*,\s*(?:(?:"\w[\w\.\s]*")|(?:'\w[\w\.\s]*'))\@\w+)*\)/
				},
				{
					// Literale Resourcen (one liner)
					// "some string"@de
					// 'some other string'@en
					token: "support.variable",
					regex: /(?:(?:"\w[\w\s]*")|(?:'\w[\w\s]*'))\@\w+/
				},
				{
					// Model constants
					// `DemoTypes:AChild#parent`
					token: "support.constant",
					regex: /`\w[\w\.]*(:\w[\w\.]*)?(#\w[\w\.]*)?`/
				},
				{
					// Single quoted strings
					// 'text'
					token: "string.single",
					regex: /'(?:[^'\\]|\\.)*'/
				},
				{
					// Double quoted strings
					// "text"
					token: "string.single",
					regex: /"(?:[^"\\]|\\.)*"/
				},
				{
					// Arithmetic operators
	                token : "keyword.operator",
	                regex : /\+|-|\*|\/|%/
				},
				{
					// Boolean logic operators
					token : "keyword.operator",
					regex : /&&|and|\|\||or|==|!=|!/
				},
				{
					// Ordered logic operators
					token : "keyword.operator",
					regex : />=|<=|>|</
				}, 
				{
					// Function call operator
					token: "punctuation.operator",
					regex: /\./
				},
				{
					// Left parenthesis
					token : "paren.lparen",
	                regex : /[({]/
				},
				{
					// Right parenthesis
	                token : "paren.rparen",
	                regex : /[)}]/
				}
			],
			"comment": [
				{
					// Line comment
					token: "comment.line",
					regex: /\/\/.*$/
				},
				{
					// Block comment, may span several lines
					token: "comment.block",
					regex: /\/\*/,
					push: [
						{
							token: "comment.block",
							regex: /\*\//,
							next: "pop"
						},
						{
							defaultToken: "comment.block"
						}
					]
				}
			],
			"number": [
				{
					// Floats: 3.14, 1e10, 2.5e-3
					token: "constant.numeric",
					regex: /\b(?:[1-9]\d*|0)(?:\.\d+(?:[eE][+-]?\d+)?|[eE][+-]?\d+)/
				},
				{
					// Integers: 42, 1_000
					token: "constant.numeric",
					regex: /\b(?:[1-9](?:_?\d)*|0)/
				}
			],
			"function": [
				{
					include: "comment"
				},
				{
					include: "number"
				},
				{
					// Function begin
					token: ["support.function", "paren.lparen"],
					regex: "(\\w+)(\\()",
					push: "function"
				},
				{
					// Function end
					token: "paren.rparen",
					regex: /\)/,
					next: "pop"
				},
				{
					// Separator for function arguments
					token: "punctuation.operator",
					regex: /[, ]+/
				},
				{
					include: "lamda"
				},
				{
					// Function argument
					token: "variable.parameter",
					regex: "\\w+"
				},
				{
					include: "core"
				}
			],
			"lamda": [
				{
					// Lambda expression beginning
					// myVar -> 
					token: ["variable.parameter", "support.function"],
					regex: "(\\w+\\s*)(->)"
				},
				{
					// Variable dereference
					// $myVar
					token: "variable.other",
					regex: /\$\w+/
				}
			]
		};
		
	    this.normalizeRules();
	}
	
	// Realizes a javascript inheritance.
	oop.inherits(TLScriptHighlightRules, TextHighlightRules);
	
	// Makes it visible to the caller.
	exports.TLScriptHighlightRules = TLScriptHighlightRules;
});

services.tlscriptsearch = {
		
	/**
	 * The editor waiting for completions and the callback receiving them, null if there is none.
	 */
	_request: null,
	
	/**
	 * Remembers a request for completions, which replaces the one before.
	 */
	startRequest: function(editor, callback) {
		this._request = {editor: editor, callback: callback};
	},
	
	/**
	 * The ID of the control displaying the given editor.
	 */
	controlID: function(editor) {
		var editorID = editor.container.id;
		return editorID.substring(0, editorID.lastIndexOf('-editor'));
	},
	
	/**
	 * The completer whose help waits for the documentation a link refers to, null if there is none.
	 */
	_helpRequest: null,
	
	/**
	 * Makes a link of the help to a function or another page of the help show that documentation in place
	 * of the current one. A link to another site opens in a window of its own.
	 */
	enableHelpLinks: function(editor) {
		var completer = editor.completer;
		if (completer == null || completer.tlScriptHelpLinks) {
			return;
		}
		completer.tlScriptHelpLinks = true;
		
		var openLink = completer.onTooltipClick;
		completer.onTooltipClick = function(event) {
			var link = event.target.closest('a[href]');
			var href = link == null ? null : link.getAttribute('href');
			if (href == null || !href.startsWith('?')) {
				return openLink.call(completer, event);
			}
			event.preventDefault();
			var page = new URLSearchParams(href).get('page');
			if (page) {
				services.tlscriptsearch._helpRequest = completer;
				services.ajax.execute('dispatchControlCommand', {
					controlCommand: 'tlScriptDocumentation',
					controlID: services.tlscriptsearch.controlID(editor),
					page: page
				});
			}
		};
	},
	
	/**
	 * Shows the documentation a link of the help refers to, unless the help was closed.
	 */
	showDocumentation: function(docHTML) {
		var completer = this._helpRequest;
		this._helpRequest = null;
		if (completer == null || completer.tooltipNode == null) {
			return;
		}
		completer.tooltipNode.innerHTML = docHTML;
		completer.tooltipNode.scrollTop = 0;
	},
	
	/**
	 * The text of the given editor before the cursor.
	 */
	textToCursor: function(editor) {
		var session = editor.session;
		return session.getValue().substring(0, session.doc.positionToIndex(editor.getCursorPosition()));
	},
	
	/**
	 * Shows the given completions in a popup.
	 *
	 * Completions that arrive late are ignored: the user has typed on since they were requested, and
	 * the editor waits for those of another request.
	 *
	 * @param textToCursor The text before the cursor the completions were computed for.
	 */
	showCompletions: function(completions, textToCursor) {
		var request = this._request;
		if (request == null || this.textToCursor(request.editor) !== textToCursor) {
			return;
		}
		this._request = null;
		request.callback(null, JSON.parse(completions));
	}

}