// jsdom has no layout, but ProseMirror measures ranges and elements when it scrolls to the cursor.
// Import this once in a test that mounts the editor.
const rect = { x: 0, y: 0, width: 0, height: 0, top: 0, left: 0, right: 0, bottom: 0, toJSON: () => ({}) }
Range.prototype.getBoundingClientRect = () => rect as DOMRect
Range.prototype.getClientRects = () => [] as unknown as DOMRectList
Element.prototype.getClientRects = () => [] as unknown as DOMRectList
document.elementFromPoint = () => null
