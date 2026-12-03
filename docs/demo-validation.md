# Manual demo validation

Use updated iOS and Android builds on the same Ditto database and demo location.
Include a phone, a tablet and a third device for late-join checks. Run the
[offline automated checks](testing.md) separately; they do not test peer discovery,
radio permissions, actual camera capture or file transfer between devices.

Version 2.0 uses fresh `sale_items_v2` and `pos_orders_v2` collections. Existing
locations and settings remain. Earlier catalog/order documents are ignored;
all devices participating in a demo need updated builds.

## Catalog, carts and kitchen

| Action | Expected result |
| --- | --- |
| Create a uniquely named item with price $0, quantity 3 and no photo. | No document before Create. The new item appears at the current location on the other devices, with a generic image placeholder. |
| Add one unit to a cart, then increase to two. | Available stock becomes 2, then 1. POS and Inventory reflect the same quantity. The $0 cart stays accessible. |
| Decrease to one, remove the line, add it again and Clear. | Each action returns only the units removed. Stock ends at 3. |
| Reserve all three units. | Available stock is 0. Further adds are unavailable; payment for the three held units remains possible. |
| Pay the cart and find it in Orders. | Payment records once and does not deduct stock again. POS opens a new cart; the paid order retains its recorded lines and total. |
| Advance its kitchen ticket through Preparing, Ready and Complete. | Both platforms show the same stage changes. Completed and empty tickets disappear from KDS. Nonempty history remains in Orders while locally stored. |
| Open an item editor, change its name or photo, then alter stock from another device before Save. | Saving metadata/photo preserves the newly observed stock. An explicitly edited quantity instead sets the entered absolute value. |
| Edit a quantity by tapping its field, use Done, then try again and dismiss the keyboard. | Done applies once; dismissal leaves stock unchanged. Negative, fractional, empty and overflowing values cannot be submitted. Received negative counts remain visible. |
| Cancel creation, an edit, a crop and a delete confirmation. | No partial document, photo or quantity change is saved. |
| Delete an item present in an unpaid cart and a paid order. Repeat while the POS tab is hidden. | The unpaid line disappears when POS next observes its catalog. There is no stock credit or recreated item. Paid lines keep their recorded name, price, units and photo. |
| Delete every item at a location and create another. | The empty inventory remains usable. No seed item is resurrected. Other locations are unaffected. |

## Cart lifecycle and peer changes

| Action | Expected result |
| --- | --- |
| Leave POS, change stock on another device and return. | Fresh local observations show the current catalog/cart. Hidden tabs have no active UI queries; sync subscriptions remain active. |
| Relaunch with a nonempty unpaid cart. | It resumes while its document remains locally present. There is no cart-expiration timer or automatic stock return on relaunch. |
| Open the location picker with an active cart. Cancel, then reopen and confirm a different location. | Cancel preserves the old cart/location. Confirm returns its stock and cancels it once before activating the destination. |
| Switch with an empty, paid or already canceled cart, or select the current location. | No extra stock return. |
| Disconnect two devices that both know an item has one available unit. Reserve it on each and reconnect. | Merged stock can become -1. Add and payment show the shortage; neither silently discards the cart. Manual stock correction or removing held units lets the demo proceed. |
| Leave the selected unpaid cart overnight and exercise daily cleanup when due. | Cleanup cancels this device's selected expired unpaid cart and returns its reserved units before eviction. Reopening or overlapping cleanup does not return them twice. Paid/canceled/newer selections and cached peer carts do not restock. The existing cutoff/cadence and normal new-cart path remain. |
| Start fresh devices separately, then let them meet. Restart after editing/deleting starter items. | The deterministic starter menu does not double initial stock or overwrite edits, deletions, custom items or removed photos. |

## Photos, navigation and accessibility

- Take a photo, import from the library and browse files on both platforms. Adjust
  the initial square crop with pan/zoom, cancel it, then use it. Saved photos fit
  the rounded containers without changing card dimensions.
- Join from a device without the image files. Placeholders appear immediately;
  images update when files arrive, independently of document emissions. Replace
  and remove the catalog photo while its image is visible on another device.
  Existing order lines retain their recorded reference. Stock actions remain usable.
- On phones, verify iPhone swipe Edit and Android overflow Edit item, plus the
  numeric keyboard and Done. Check focused fields above the keyboard, a long
  item name and larger text. On tablets, check visible Edit and usable modal forms.
- Scroll a long POS catalog from top to bottom. Phone cart access stays pinned;
  tablet catalog and cart scroll independently. Repeat with empty, $0 and invalid
  carts, in portrait, landscape and a narrow tablet window.
- Verify POS, KDS, Orders, Inventory, Settings tab order; read-only location headers;
  the Settings location picker and Tools link; real build/SDK footer values; and
  System/Light/Dark appearance. Change appearance while a form is open.
- Check both partial KDS empty columns on tablets. Fully empty KDS, Inventory and
  Orders use a bare full-screen empty state. Phone KDS uses one vertical ticket list.
- With more than 50 nonempty local orders, navigate Orders pages and edit/delete
  records from another device. Page counts and date order update; empty carts and
  other locations stay excluded. Existing retention governs what is locally present.
- Use VoiceOver/TalkBack and large text with row actions, cart controls, dialogs,
  pagination and photo input. Native permission prompts and denied permissions
  need real-device review, including Android 12/12L location permissions.

Record the tested build/commit, device/OS, scenario, result and any reproduction
steps in the release's acceptance record. Component renders and one-store tests
are useful evidence for their own paths; they do not complete the peer/device checks.
