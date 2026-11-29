# 5. Import Facebook posts

Facebook Marketplace and group contents are behind a login, so ErdőOtthon never fetches them and never asks for your Facebook password. Instead you bring posts in yourself. There are three ways, from simplest to most automated.

## A. Search shortcuts (no import)

The **Keresés** (Search) tab lists the property portals plus **15 watched rental group names**. Each opens a Facebook group search in your browser. Join the group on Facebook as usual.

## B. Save the group, share single posts

1. After joining, copy the group link (`https://www.facebook.com/groups/<id-or-name>`).
2. In **Források → Facebook-csoportok → + Facebook-csoport hozzáadása** enter a name and the link. Only direct `facebook.com/groups/…` links are accepted.
3. To import a post, copy/share its link:
    - **Android:** use the system *Share* sheet and pick ErdőOtthon.
    - **Web:** press **+ Hirdetés**, paste the post URL and text.
4. In the import form the group is preselected for group post URLs. Fill in what the post states; unknown stays *Tisztázandó*.

Removing a saved group also removes the posts imported under it. Saved groups are **not** polled by the scheduled refresh.

## C. Bulk import with the bookmarklet (web, closed groups)

The collector runs **in your own browser**, on a page you are already allowed to see. It doesn't scroll, send requests, handle login, or read comments.

1. In the web app open **Források → Zárt Facebook-csoportok**.
2. Drag the **ErdőOtthon FB-gyűjtő** link to your bookmarks bar.
3. On Facebook, open the group as a member and scroll until the posts you want are loaded.
4. Click the bookmarklet. It copies the loaded posts' text and links as JSON to your clipboard.
5. Paste into the import box and press **Bejegyzések importálása**.

What the import does:

- Creates (or updates) the group as a source.
- Takes up to 300 posts; skips posts shorter than 30 characters or whose link is outside that group.
- **Skips "looking for a flat" posts** (people seeking, not offering).
- Extracts the price from phrases like `230e/hó`, `195k`, `220 000 Ft/hó`, and the district or town from the text; marks `eladó` as sale, otherwise rent.
- Re-importing the same post does not duplicate it.
- Locates the listings and runs scam-signal checks afterwards.

!!! note "Privacy and rules"
    Imported Facebook posts stay in your private database and are never included in the public GitHub Pages snapshot (import isn't available there at all). Facebook's markup changes often, so the collector may find fewer posts over time. Respect each group's rules about collecting content.

## Next

[Build the Android app →](06-android-app.md)
