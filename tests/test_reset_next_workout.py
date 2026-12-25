import functools
import http.server
import json
import os
import threading
from pathlib import Path

import pytest
from playwright.sync_api import sync_playwright

REPO_ROOT = Path(__file__).resolve().parent.parent
STORAGE_KEY = "gains-tracker-data"
LOGGED_A = {
    "sessions": [
        {
            "date": "2026-01-05T10:00:00.000Z",
            "workout": "A",
            "lifts": [
                {"id": "squat", "name": "Squat", "type": "weight", "weight": 20, "result": "hit"},
                {"id": "bench", "name": "Bench Press", "type": "weight", "weight": 20, "result": "hit"},
                {"id": "row", "name": "Barbell Row", "type": "weight", "weight": 20, "result": "hit"},
                {"id": "plank", "name": "Plank", "type": "bodyweight", "result": "hit"},
            ],
        }
    ]
}


@pytest.fixture(scope="module")
def base_url():
    handler = functools.partial(http.server.SimpleHTTPRequestHandler, directory=str(REPO_ROOT))
    server = http.server.ThreadingHTTPServer(("127.0.0.1", 0), handler)
    threading.Thread(target=server.serve_forever, daemon=True).start()
    yield f"http://127.0.0.1:{server.server_address[1]}"
    server.shutdown()


@pytest.fixture(scope="module")
def browser():
    with sync_playwright() as p:
        browser = p.chromium.launch(executable_path=os.environ.get("CHROME_PATH") or None)
        yield browser
        browser.close()


@pytest.fixture
def page(browser):
    context = browser.new_context()
    page = context.new_page()
    page.on("dialog", lambda dialog: dialog.accept())
    yield page
    context.close()


def workout_letter(page):
    return page.locator("#workout-letter").inner_text()


@pytest.mark.parametrize("html_file", ["index.html", "strength_tracker-1.html"])
def test_reset_to_workout_a_survives_reload_until_next_session(page, base_url, html_file):
    page.goto(f"{base_url}/{html_file}")
    page.evaluate("([k, v]) => localStorage.setItem(k, v)", [STORAGE_KEY, json.dumps(LOGGED_A)])
    page.reload()
    assert workout_letter(page) == "B"

    page.click("#tab-admin")
    page.click("#reset-next-btn")
    page.click("#tab-today")
    assert workout_letter(page) == "A"

    page.reload()
    assert workout_letter(page) == "A"
    assert page.locator("#session-count").inner_text() == "1"

    page.locator(".hit-btn").evaluate_all("buttons => buttons.forEach(b => b.click())")
    page.click("#save-session-btn")
    assert workout_letter(page) == "B"

    page.reload()
    assert workout_letter(page) == "B"
    assert page.locator("#session-count").inner_text() == "2"
