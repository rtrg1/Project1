import json

import pytest

from test_reset_next_workout import LOGGED_A, STORAGE_KEY, base_url, browser, page  # noqa: F401

# Records calls the web app makes to the Android bridge (window.IronLogAndroid).
FAKE_BRIDGE = """
window.__bridgeCalls = [];
window.IronLogAndroid = {
  syncReminders: (json) => window.__bridgeCalls.push(['syncReminders', JSON.parse(json)]),
  startRestTimer: (s, t, b) => window.__bridgeCalls.push(['startRestTimer', s, t, b]),
  cancelRestTimer: () => window.__bridgeCalls.push(['cancelRestTimer']),
  notificationStatus: () => 'granted',
  requestNotificationPermission: () => {},
  testNotification: () => {},
  exportBackup: () => {},
};
"""


def open_app(page, base_url, html_file, data=None, bridge=True):
    if bridge:
        page.add_init_script(FAKE_BRIDGE)
    page.goto(f"{base_url}/{html_file}")
    if data is not None:
        page.evaluate("([k, v]) => localStorage.setItem(k, v)", [STORAGE_KEY, json.dumps(data)])
        page.reload()
    page.wait_for_selector("#today-panel.active")


def calls(page, name):
    return [c for c in page.evaluate("window.__bridgeCalls") if c[0] == name]


@pytest.mark.parametrize("html_file", ["index.html", "strength_tracker-1.html"])
def test_workout_reminder_lists_next_workout_with_progressed_weights(page, base_url, html_file):
    open_app(page, base_url, html_file, LOGGED_A)
    payload = calls(page, "syncReminders")[-1][1]
    workout = next(r for r in payload["reminders"] if r["id"] == "workout")
    assert workout["days"] == [1, 3, 5]
    assert (workout["hour"], workout["minute"]) == (17, 30)
    assert "Workout B" in workout["title"]
    assert "Squat: 3x5 @ 22.5 kg" in workout["body"]
    assert "Deadlift: 1x5 @ 20 kg" in workout["body"]
    assert payload["lastSessionDate"] is not None
    meal_ids = {r["id"] for r in payload["reminders"] if r["channel"] == "meals"}
    assert {"meal-breakfast", "meal-lunch", "meal-pre", "meal-post"} <= meal_ids


@pytest.mark.parametrize("html_file", ["index.html", "strength_tracker-1.html"])
def test_plan_changes_are_persisted_and_resynced(page, base_url, html_file):
    open_app(page, base_url, html_file)
    page.click("#tab-plan")
    page.click('.day-btn[data-day="6"]')
    page.fill("#workout-time", "07:00")
    page.dispatch_event("#workout-time", "change")
    page.select_option("#workout-lead", "60")
    page.fill("#bodyweight", "80")
    page.dispatch_event("#bodyweight", "change")

    payload = calls(page, "syncReminders")[-1][1]
    workout = next(r for r in payload["reminders"] if r["id"] == "workout")
    assert workout["days"] == [1, 3, 5, 6]
    assert (workout["hour"], workout["minute"]) == (6, 0)
    pre = next(r for r in payload["reminders"] if r["id"] == "meal-pre")
    assert (pre["hour"], pre["minute"]) == (5, 30)
    assert "144g protein" in pre["body"]
    assert "144g" in page.inner_text("#targets")

    page.reload()
    page.wait_for_selector("#today-panel.active")
    payload = calls(page, "syncReminders")[-1][1]
    workout = next(r for r in payload["reminders"] if r["id"] == "workout")
    assert workout["days"] == [1, 3, 5, 6]


@pytest.mark.parametrize("html_file", ["index.html", "strength_tracker-1.html"])
def test_finishing_a_set_starts_rest_timer_for_next_set(page, base_url, html_file):
    open_app(page, base_url, html_file)
    page.click('.set-chip[data-lift="squat"][data-set="1"]')
    start = calls(page, "startRestTimer")[-1]
    assert start[1] == 180
    assert start[3] == "Squat — set 2 of 3 (20 kg x 5)"
    assert page.is_visible("#rest-bar")
    assert "Squat — set 2 of 3" in page.inner_text("#rest-info")

    page.click('.set-chip[data-lift="squat"][data-set="3"]')
    start = calls(page, "startRestTimer")[-1]
    assert start[3] == "Bench Press — set 1 of 3 (20 kg x 5)"

    page.click("#rest-skip")
    assert not page.is_visible("#rest-bar")
    assert calls(page, "cancelRestTimer")


@pytest.mark.parametrize("html_file", ["index.html", "strength_tracker-1.html"])
def test_rest_timer_works_in_plain_browser(page, base_url, html_file):
    open_app(page, base_url, html_file, bridge=False)
    page.click('.set-chip[data-lift="bench"][data-set="1"]')
    assert page.is_visible("#rest-bar")
    assert page.inner_text("#rest-time") in ("2:00", "1:59")
