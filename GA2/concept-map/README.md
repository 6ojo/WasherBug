# little connections

a simple, offline concept-map notebook for ga2. no installation, accounts, build step, or network connection needed.

## open

double-click `index.html` in this folder. keep `style.css` and `app.js` beside it.

optional: from this folder, run `python -m http.server 8765 --bind 127.0.0.1`, then visit `http://127.0.0.1:8765`.

## use

- paste one concept per line and choose **add to canvas**. new concepts form a chain; additional lists continue from the last concept.
- type directly inside a circle or select it and edit its text in the sidebar. text automatically grows or shrinks to fit the bubble and stays centered.
- drag a circle’s rim to move it. drag the paper to pan. use the zoom controls or ctrl/cmd + mouse wheel to zoom, and **fit** to see the map.
- select a bubble and use **bubble size** to scale it from 50% to 250%. **apply this size to all bubbles** resizes the whole map. text and connection endpoints adjust automatically; sizes are saved and exported.
- choose a color swatch or use the custom color picker for the selected circle.
- click any connection once to remove it.
- choose **connect**, then click two circle rims to connect them. escape exits connect mode.
- remove a selected circle with the sidebar button. undo and redo restore map edits, including removed circles and connections.
- keyboard: tab to a circle’s rim; arrow keys move it, shift + arrows move farther, enter selects/connects, delete removes. tab to a line and press enter to disconnect.
- maps autosave in the current browser. **save a copy** downloads an editable `.json` file; **open map** imports it. opening over an existing map asks before replacement and can be undone.

browser storage belongs to that browser and origin. private browsing, cleared browser data, moved files, or a different browser may lose access to an autosave; keep downloaded copies of maps you want to retain. if the browser blocks storage, the header says autosave is unavailable.

up to 200 circles, 500 characters per circle, and 3,000 connections. imported files are validated before replacing the map. text is treated as plain text.

built with plain html, css, javascript, and svg. the example is placeholder content, not coursework or a completed ga2 deliverable.

## selections and saved groups

- hold the middle mouse button and drag anywhere on the canvas (including over bubbles) to pan. left-dragging blank paper still works.
- hold ctrl and left-drag in either direction to draw a selection box. bubbles fully inside the box are selected, accounting for their sizes and current zoom. ctrl + shift + drag adds to a selection.
- ctrl-click a bubble to add or remove it. escape clears the selection or cancels an unfinished selection box.
- drag any selected bubble’s rim to move the selection together. the sidebar’s color and size controls apply to every selected bubble. individual text editing is available when exactly one bubble is selected.
- under **saved groups**, name the current selection and click **save**. click its name later to select those same bubbles. a bubble can belong to several groups. the × removes the saved group while keeping its bubbles.
- groups are included in browser autosave and editable json import/export. old maps without groups still work. deleting bubbles updates their group memberships; undo restores both.
