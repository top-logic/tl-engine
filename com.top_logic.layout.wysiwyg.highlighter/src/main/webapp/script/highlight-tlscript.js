/**
 * Definition of TL-Script for highlight.js, for code of the class "language-tlscript".
 */
hljs.registerLanguage('tlscript', function(hljs) {
	var NAME = '[A-Za-z_][A-Za-z0-9_]*';
	
	var KEYWORDS = {
		keyword: 'switch default tuple this and or',
		literal: 'true false null'
	};
	
	var STRING = {
		scope: 'string',
		variants: [
			{begin: '"""', end: '"""'},
			{begin: '#?"', end: '"'},
			{begin: "#?'", end: "'"}
		],
		contains: [hljs.BACKSLASH_ESCAPE]
	};
	
	var CODE = [
		hljs.C_LINE_COMMENT_MODE,
		hljs.C_BLOCK_COMMENT_MODE,
		STRING,
		{scope: 'meta', begin: '@[A-Za-z]+(-[A-Za-z0-9]+)*'},
		{scope: 'symbol', begin: '`', end: '`', illegal: '\\n'},
		{scope: 'variable', begin: '\\$' + NAME},
		{scope: 'number', begin: '\\b[0-9][0-9_]*(\\.[0-9]+)?([eE][+-]?[0-9]+)?'},
		{scope: 'params', begin: NAME + '(?=\\s*->)'},
		{scope: 'title.function', begin: '(?!(switch|tuple|and|or)\\b)\\b' + NAME + '(?=\\s*\\()'}
	];
	
	// Code in the braces of HTML, or a block or dictionary in code.
	var BRACES = {begin: '\\{', end: '\\}', keywords: KEYWORDS, contains: CODE};
	
	var HTML = {begin: '\\{\\{\\{', end: '\\}\\}\\}', subLanguage: 'xml', contains: [BRACES]};
	
	CODE.push(HTML, BRACES);
	
	return {
		name: 'TL-Script',
		// The language is only used for code that names it, not guessed for a text of any kind.
		disableAutodetect: true,
		keywords: KEYWORDS,
		contains: CODE
	};
});
