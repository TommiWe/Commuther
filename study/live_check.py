"""Opens the published study in a real browser and checks the live map, forecast and routing."""
import os
import sys
import time
import urllib.request
from playwright.sync_api import sync_playwright

# Set STUDY_URL to check another copy, such as one served locally.
URL = os.environ.get("STUDY_URL") or "https://tommiwe.github.io/Commuther/"

for attempt in range(40):
    try:
        if b"Commuther study" in urllib.request.urlopen(URL, timeout=20).read():
            break
    except OSError as error:
        print("waiting:", error)
    time.sleep(15)
else:
    sys.exit("The page never appeared")

with sync_playwright() as p:
    page = p.chromium.launch().new_page(viewport={"width": 390, "height": 780})
    errors, tiles = [], []
    page.on("pageerror", lambda e: errors.append(str(e)))
    page.on("response", lambda r: tiles.append(r.status) if "tile.openstreetmap.org" in r.url else None)
    page.goto(URL + "?reset=1")
    page.get_by_label("Identification code").fill("LIVE")
    page.get_by_role("button", name="Continue").click()
    print("test mode banner:", page.locator("#banner").is_visible())
    # Consent is not submitted, so that no row reaches the results sheet. Jump to exploring.
    page.evaluate("localStorage.setItem('commuther-study-v1', JSON.stringify({step:'intro1',record:{},commutes:[],sent:true}))")
    page.reload()
    page.get_by_role("button", name="Start").click()
    page.get_by_role("button", name="Add new commute").click()
    page.get_by_role("button", name="Upload GPX file").click()
    page.get_by_role("button", name="Morning_commute.gpx").click()
    page.get_by_role("button", name="Return", exact=True).click()
    page.locator(".rows .row").first.wait_for(timeout=40000)
    print("live weather:", [r.get_attribute("aria-label") for r in page.locator(".rows .row").all()])
    page.get_by_role("button", name="My routes").click()
    page.get_by_role("button", name="Add new commute").click()
    page.get_by_role("button", name="Choose start and finish").click()
    box = page.locator(".pick .map").bounding_box()
    page.mouse.click(box["x"] + 120, box["y"] + 150)
    time.sleep(1)
    page.mouse.click(box["x"] + 260, box["y"] + 280)
    page.locator(".hint", has_text="min by bike").wait_for(timeout=40000)
    print("routing:", page.locator(".hint").inner_text())
    print("map tiles:", len(tiles), "statuses", sorted(set(tiles)))
    print("page errors:", errors)
    sys.exit(1 if errors or 200 not in tiles else 0)
