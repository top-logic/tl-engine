

colorChooser = {

	dialogId : null,
	composerId : null,
	previewId : null,
    colorOfElement: null,
    
    initColorComposer: function() {
		colorChooser.makemovable(this.getColorFieldElement(), 192, 192, this.getCircleElement(), 12, 12, true, true, function(left, top) {colorChooser.calculateSV(left, top);});
		colorChooser.makemovable(this.getColorLineElement(), null, 192, this.getHLineElement(), 30, 12, false, true, function(left, top) {colorChooser.calculateHue(left, top);});
		colorChooser.updateDynamicField();
    },
    
    colorCellClick: function(id){
    	var element = document.getElementById(id);
    	if (BAL.DOM.containsClass(element, "noColor")) {
    		return false;
    	}
        colorChooser.colorOfElement = new colorChooser.MyColor(element.style.backgroundColor);
        colorChooser.updateRGBHexFields();
        colorChooser.updatePreview();
        colorChooser.sendPreview();
        return false;
    },
    
    updateRGBHexFields: function(){
        this.getRedElement().value = colorChooser.colorOfElement.R;
        this.getGreenElement().value = colorChooser.colorOfElement.G;
        this.getBlueElement().value = colorChooser.colorOfElement.B;
        this.getHexElement().value = colorChooser.colorOfElement.HEX;
    },
    
    getRedElement: function() {
    	return services.ajax.topWindow.document.getElementById(colorChooser.dialogId + "-red");
    },
    
    getGreenElement: function() {
    	return services.ajax.topWindow.document.getElementById(colorChooser.dialogId + "-green");
    },
    
    getBlueElement: function() {
    	return services.ajax.topWindow.document.getElementById(colorChooser.dialogId + "-blue");
    },
    
    getHexElement: function() {
    	return services.ajax.topWindow.document.getElementById(colorChooser.dialogId + "-hex");
    },
    
    getPreviewElement: function() {
    	return services.ajax.topWindow.document.getElementById(colorChooser.previewId);
    },

    
    // Composer
    getCircleElement: function() {
    	return services.ajax.topWindow.document.getElementById(colorChooser.composerId + "-circle");
    },
    
    getHLineElement: function() {
    	return services.ajax.topWindow.document.getElementById(colorChooser.composerId + "-hline");
    },
    
    getColorFieldElement: function() {
    	return services.ajax.topWindow.document.getElementById(colorChooser.composerId + "-colorField");
    },
    
    getColorLineElement: function() {
    	return services.ajax.topWindow.document.getElementById(colorChooser.composerId + "-colorLine");
    },
    
    updatePreview: function(){
        this.getPreviewElement().style.backgroundColor = colorChooser.colorOfElement.HEX;
    },

    sendPreview: function(){
		services.ajax.execute('dispatchControlCommand', {
			controlCommand : 'setColor',
			controlID : colorChooser.previewId,
			value: colorChooser.colorOfElement.HEX
		}, /*useWaitPane*/ false);
    },
    
    updateDynamicField: function(){
    	if (this.getCircleElement() != null) {
    		this.getCircleElement().style.left = this.getColorFieldElement().offsetLeft + colorChooser.colorOfElement.S * 180 + "px";
    		this.getCircleElement().style.top =  this.getColorFieldElement().offsetTop + (1 - colorChooser.colorOfElement.V) * 180 + "px";
    		this.getHLineElement().style.top = this.getColorLineElement().offsetTop + 180 - 0.5 * colorChooser.colorOfElement.H + "px";
    		this.getColorFieldElement().style.backgroundColor = Hsv2RgbHex(colorChooser.colorOfElement.H, 1, 1);
    	}
    },
    
    fieldChanged: function(element){
        if (element == this.getRedElement() || element == this.getGreenElement() || element == this.getBlueElement()) {
            if (parseInt(element.value) >= 0 && parseInt(element.value) <= 255) {
                colorChooser.colorOfElement.setRGB(this.getRedElement().value, this.getGreenElement().value, this.getBlueElement().value);
                this.getHexElement().value = colorChooser.colorOfElement.HEX;
            }
            else {
                alert("Just integers 0 <= x <= 255");
            }
        }
        if (element == this.getHexElement()) {
            var val = element.value.toLowerCase();
            var colorInCorrectForm = val.length == 7 && val.charAt(0) == "#";
            var i = 1;
            while (colorInCorrectForm && i < 7) {
                var currentCharCode = val.charCodeAt(i);
                colorInCorrectForm &= ((97 <= currentCharCode && currentCharCode <= 102) || (48 <= currentCharCode && currentCharCode <= 57));
                i++;
            }
            if (colorInCorrectForm) {
                colorChooser.colorOfElement.setHex(this.getHexElement().value);
                this.getRedElement().value = colorChooser.colorOfElement.R;
                this.getGreenElement().value = colorChooser.colorOfElement.G;
                this.getBlueElement().value = colorChooser.colorOfElement.B;
            }
            else {
                alert("Just a hex-Color");
            }
        }
        colorChooser.updateDynamicField();
        colorChooser.updatePreview();
        colorChooser.sendPreview();
        return false;
    },
    
    makemovable: function(outerElement, widthOuter, heightOuter, innerElement, widthInner, heightInner, horizontal, vertical, callbackFunction){
	    services.ajax.topWindow.jQuery(innerElement).css("position", "absolute").css("margin", "0px");
	        // left mouse button hold?
        var mousedown = false;
	        // mouse in the outer element
        var mouseInOuterElementLeft = true;
        var mouseInOuterElementTop = true;
	        // absolute position of the outer element
        var absOuterPosition = BAL.getAbsoluteElementPosition(outerElement);
	        // position of the outer element relative to its parent
        var relOuterPositionLeft = outerElement.offsetLeft;
        var relOuterPositionTop = outerElement.offsetTop;
	        // difference between the absolute and the relative position of the outer element
        var deltaOuterPositionLeft;
        var deltaOuterPositionTop;
	        // absolute position of the inner element
        var absoluteInnerPositionLeft = absOuterPosition.x;
        var absoluteInnerPositionTop = absOuterPosition.y;
	        // distance from the mouseposition in the inner element to the border of the inner element
        var deltaMousePositionLeft;
        var deltaMousePositionTop;
        services.ajax.topWindow.jQuery(innerElement).css("left", relOuterPositionLeft + "px").css("top", relOuterPositionTop + "px");
        
	    function down(event){
            mousedown = true;
            absOuterPosition = BAL.getAbsoluteElementPosition(outerElement);
            relOuterPositionLeft = outerElement.offsetLeft;
            relOuterPositionTop = outerElement.offsetTop;
            deltaOuterPositionLeft = relOuterPositionLeft - absOuterPosition.x;
            deltaOuterPositionTop = relOuterPositionTop - absOuterPosition.y;
            services.ajax.topWindow.jQuery(services.ajax.topWindow.document).mousemove(move);
            services.ajax.topWindow.jQuery(services.ajax.topWindow.document).mouseup(setMousedownFalse);
            services.ajax.topWindow.jQuery(services.ajax.topWindow.document).mouseout(out);
        }
	        
        function downInner(event){
            down(event);
            absoluteInnerPositionLeft = BAL.getAbsoluteElementPosition(innerElement).x;
            absoluteInnerPositionTop = BAL.getAbsoluteElementPosition(innerElement).y;
            deltaMousePositionLeft = absoluteInnerPositionLeft - event.pageX;
            deltaMousePositionTop = absoluteInnerPositionTop - event.pageY;
            return false;
        }
	        
        function downOuter(event){
            down(event);
            absoluteInnerPositionLeft = event.pageX;
            absoluteInnerPositionTop = event.pageY;
            deltaMousePositionLeft = -widthInner / 2;
            deltaMousePositionTop = -heightInner / 2;
            if (window.event) 
                deltaMousePositionTop += heightInner/2;
            move(event)
            return false;
        }
	        
        function out(event){
            if (event.target == services.ajax.topWindow.document.body) 
                setMousedownFalse();
            return false;
        }
        
        function setMousedownFalse(){
            mousedown = false;
            services.ajax.topWindow.jQuery(services.ajax.topWindow.document).unbind("mousemove", move);
            services.ajax.topWindow.jQuery(services.ajax.topWindow.document).unbind("mouseup", setMousedownFalse);
            services.ajax.topWindow.jQuery(services.ajax.topWindow.document).unbind("mouseout", out);
            
            colorChooser.sendPreview();
            
            return false;
        }
        
        function move(event){
            if (mousedown) {
                var newPosition;
                if (horizontal) {
                    var left = event.pageX;
                    if (left < absOuterPosition.x - deltaMousePositionLeft) {
                        mouseInOuterElementLeft = false;
                        newPosition = absOuterPosition.x;
                    }
                    else {
                        if (left > absOuterPosition.x + widthOuter - widthInner - deltaMousePositionLeft) {
                            mouseInOuterElementLeft = false;
                            newPosition = absOuterPosition.x + widthOuter - widthInner;
                        }
                        else {
                            if (mouseInOuterElementLeft) {
                                newPosition = left + deltaMousePositionLeft;                                
                            }
                            mouseInOuterElementLeft = true;                            
                        }
                    }
                    if(newPosition != undefined)
                    	absoluteInnerPositionLeft = newPosition;
                    services.ajax.topWindow.jQuery(innerElement).css("left", absoluteInnerPositionLeft + deltaOuterPositionLeft + "px");
                }
                if (vertical) {
                    var top = event.pageY;
                    if (top < absOuterPosition.y - deltaMousePositionTop) {
                        mouseInOuterElementTop = false;
                        newPosition = absOuterPosition.y;
                    }
                    else {
	                        if (top > absOuterPosition.y + heightOuter - heightInner - deltaMousePositionTop) {
	                            mouseInOuterElementTop = false;
	                            newPosition = absOuterPosition.y + heightOuter - heightInner;
	                        }
	                        else {
	                           if (mouseInOuterElementTop) {
		                                newPosition = top + deltaMousePositionTop;		                                
	                           }
	                           mouseInOuterElementTop = true;
		                    }
	                }
                    if(newPosition != undefined)
                    	absoluteInnerPositionTop = newPosition;
                    services.ajax.topWindow.jQuery(innerElement).css("top", absoluteInnerPositionTop + deltaOuterPositionTop + "px");
                }
                if(BAL.getAbsoluteElementPosition(innerElement).y == undefined)
                	BAL.getAbsoluteElementPosition(innerElement).y;
                callbackFunction(BAL.getAbsoluteElementPosition(innerElement).x - absOuterPosition.x, BAL.getAbsoluteElementPosition(innerElement).y - absOuterPosition.y);
            }
	        return false;
	    }
	    
        services.ajax.topWindow.jQuery(innerElement).mousedown(downInner);
        services.ajax.topWindow.jQuery(outerElement).mousedown(downOuter);
    },
    
    calculateHue: function(left, top){
        colorChooser.colorOfElement.setHSV((360 / 180) * (180 - top), colorChooser.colorOfElement.S, colorChooser.colorOfElement.V); //180 = height of the color line
        colorChooser.updateRGBHexFields();
        colorChooser.updatePreview();
        this.getColorFieldElement().style.backgroundColor = Hsv2RgbHex(colorChooser.colorOfElement.H, 1, 1);
    },
    
    /** Calculates the s and v-part of the color depending on the position of the circle.
     *  Updates rgb and hex fields and colorOfMyElement.
     */
    calculateSV: function(left, top){
    	var s = left / 180;
    	var v = 1 - top / 180;
    	
    	s = (s < 0) ? 0 : (s > 1) ? 1 : s;
    	v = (v < 0) ? 0 : (v > 1) ? 1 : v;
    	
        colorChooser.colorOfElement.setHSV(colorChooser.colorOfElement.H, s, v); //1^st 180 = width of the color field; 2^nd 180 = height of the color field
        colorChooser.updateRGBHexFields();
        colorChooser.updatePreview();
    },
    
            //The argument initialColor is an optional argument of the form 
            //"rgb ( xxx , yyy , zzz )" or "# xx yy zz". Blanks are irrelevant.
    
    MyColor: function(initialColor){
	    this.setHSV = function(h, s, v){
	        this.H = h;
	        this.S = s;
	        this.V = v;
	        while (this.H >= 360) 
	            this.H -= 360;
	        var RGB = Hsv2RgbInteger(this.H, this.S, this.V);
	        this.R = RGB[0];
	        this.G = RGB[1];
	        this.B = RGB[2];
	        this.HEX = RgbInteger2RgbHex(this.R, this.G, this.B).toLowerCase();
	    }
	    this.setRGB = function(r, g, b){
	        this.R = r;
	        this.G = g;
	        this.B = b;
	        var HSV = RgbInteger2Hsv(r, g, b);
	        this.H = HSV[0];
	        this.S = HSV[1];
	        this.V = HSV[2];
	        while (this.H >= 360) 
	            this.H -= 360;
	        this.HEX = RgbInteger2RgbHex(this.R, this.G, this.B).toLowerCase();
	    }
	    this.setHex = function(hex){
	        this.HEX = hex.toLowerCase();
	        var RGB = RgbHex2RgbInteger(hex);
	        this.R = RGB[0];
	        this.G = RGB[1];
	        this.B = RGB[2];
	        var HSV = RgbInteger2Hsv(this.R, this.G, this.B);
	        this.H = HSV[0];
	        this.S = HSV[1];
	        this.V = HSV[2];
	        while (this.H >= 360) 
	            this.H -= 360;
	    }
	    if (initialColor) {
	        /* removes all blanks*/
	        var initial = initialColor.toLowerCase().replace(/ /, "");
	        if (initial.charAt(0) == "#") 
	            this.setHex(initial)
	        else 
	            if (initial.substring(0, 4) == "rgb(") {
	                this.R = parseInt(initial.substring(4, initial.indexOf(",")));
	                initial = initial.substring(initial.indexOf(",") + 1);
	                this.G = parseInt(initial.substring(0, initial.indexOf(",")));
	                this.B = parseInt(initial.substring(initial.indexOf(",") + 1, initial.indexOf(")")));
	                this.setRGB(this.R, this.G, this.B);
	            }
	            else 
	                this.setHex("#000000");
	    }
    }
}

/**
 * The integer red, green and blue components (0 to 255) of a color in the HSV color space.
 *
 * @param h The hue in degrees.
 * @param s The saturation between 0 and 1.
 * @param v The value (brightness) between 0 and 1.
 * @returns Array of the three components.
 */
function Hsv2RgbInteger(h, s, v) {
	// On the color circle, each component is at its maximum for 120 degrees around its own primary color, at its
	// minimum for 120 degrees around the opposite color, and linear in between.
	function component(primaryHue) {
		var distance = Math.abs(h - primaryHue) % 360;
		distance = Math.min(distance, 360 - distance);
		var share = Math.min(Math.max(2 - distance / 60, 0), 1);
		return Math.round(255 * v * (1 - s * (1 - share)));
	}
	return [component(0), component(120), component(240)];
}

/**
 * The hue in degrees (0 to 360, exclusive), the saturation and the value (both between 0 and 1) of a color.
 *
 * @param r The red component, an integer between 0 and 255, or the text of a field with such a number. The same
 *        holds for the other components.
 * @returns Array of hue, saturation and value. The hue of a gray color is 0.
 */
function RgbInteger2Hsv(r, g, b) {
	var red = parseInt(r, 10);
	var green = parseInt(g, 10);
	var blue = parseInt(b, 10);
	var max = Math.max(red, green, blue);
	var chroma = max - Math.min(red, green, blue);

	var sector = 0;
	if (chroma > 0) {
		if (max == red) {
			sector = (green - blue) / chroma;
		} else if (max == green) {
			sector = 2 + (blue - red) / chroma;
		} else {
			sector = 4 + (red - green) / chroma;
		}
	}
	return [(60 * sector + 360) % 360, max == 0 ? 0 : chroma / max, max / 255];
}

/**
 * The color in the form "#rrggbb".
 *
 * @param r The red component, an integer between 0 and 255, or the text of a field with such a number. The same
 *        holds for the other components.
 */
function RgbInteger2RgbHex(r, g, b) {
	return "#" + [r, g, b].map(function(component) {
		return ("0" + parseInt(component, 10).toString(16)).slice(-2);
	}).join("");
}

/**
 * The integer red, green and blue components of a color in the form "#rrggbb".
 *
 * @returns Array of the three components.
 */
function RgbHex2RgbInteger(hex) {
	return [1, 3, 5].map(function(start) {
		return parseInt(hex.substring(start, start + 2), 16);
	});
}

/** The color in the HSV color space in the form "#rrggbb", see Hsv2RgbInteger(). */
function Hsv2RgbHex(h, s, v) {
	var rgb = Hsv2RgbInteger(h, s, v);
	return RgbInteger2RgbHex(rgb[0], rgb[1], rgb[2]);
}
