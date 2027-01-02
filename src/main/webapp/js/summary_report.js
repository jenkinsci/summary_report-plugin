/*
 * Summary Display plugin behaviour: tabs and remembered accordion state.
 * Loaded as an external file so it works with Jenkins' Content Security Policy.
 * Table sorting uses Jenkins core by default, with optional DataTables support.
 */
(function () {
    "use strict";

    var STORAGE_PREFIX = "jenkins.summary_report:";

    function load(key) {
        try {
            return window.localStorage.getItem(STORAGE_PREFIX + key);
        } catch (e) {
            return null;
        }
    }

    function save(key, value) {
        try {
            if (value === null) {
                window.localStorage.removeItem(STORAGE_PREFIX + key);
            } else {
                window.localStorage.setItem(STORAGE_PREFIX + key, value);
            }
        } catch (e) {
            // storage unavailable (private mode, quota): state is simply not remembered
        }
    }

    function childrenWithClass(element, className) {
        var result = [];
        for (var i = 0; i < element.children.length; i++) {
            if (element.children[i].classList.contains(className)) {
                result.push(element.children[i]);
            }
        }
        return result;
    }

    function initTabs(container) {
        if (container.getAttribute("data-summary-report-ready")) {
            return;
        }
        container.setAttribute("data-summary-report-ready", "true");

        var key = container.getAttribute("data-summary-report-key");
        var bar = childrenWithClass(container, "summary_report_tab_bar")[0];
        var buttons = bar ? childrenWithClass(bar, "summary_report_tab") : [];
        var panels = childrenWithClass(container, "summary_report_tab_panel");

        function select(index) {
            if (index < 0 || index >= buttons.length) {
                index = 0;
            }
            for (var i = 0; i < buttons.length; i++) {
                var active = i === index;
                buttons[i].classList.toggle("summary_report_tab--active", active);
                buttons[i].setAttribute("aria-selected", active ? "true" : "false");
                if (panels[i]) {
                    if (active) {
                        panels[i].removeAttribute("hidden");
                    } else {
                        panels[i].setAttribute("hidden", "hidden");
                    }
                }
            }
        }

        for (var i = 0; i < buttons.length; i++) {
            buttons[i].addEventListener("click", function (event) {
                var index = parseInt(event.currentTarget.getAttribute("data-index"), 10) || 0;
                select(index);
                save(key, String(index));
            });
        }

        select(parseInt(load(key), 10) || 0);
    }

    function initAccordion(details) {
        if (details.getAttribute("data-summary-report-ready")) {
            return;
        }
        details.setAttribute("data-summary-report-ready", "true");

        var key = details.getAttribute("data-summary-report-key");
        // A saved choice wins over what the report asks for; without one the HTML decides.
        var saved = load(key);
        if (saved === "open") {
            details.open = true;
        } else if (saved === "closed") {
            details.open = false;
        }
        // Only a change is a choice: browsers also fire "toggle" for a <details> that is open in the HTML
        // or that was opened above, and that must not be saved as if the user had asked for it.
        var state = details.open;
        details.addEventListener("toggle", function () {
            if (details.open === state) {
                return;
            }
            state = details.open;
            save(key, state ? "open" : "closed");
        });
    }
    function initAll(root) {
        var tabs = root.querySelectorAll(".summary_report_tabs");
        for (var i = 0; i < tabs.length; i++) {
            initTabs(tabs[i]);
        }

        var accordions = root.querySelectorAll(".summary_report_accordion");
        for (var j = 0; j < accordions.length; j++) {
            initAccordion(accordions[j]);
        }

        // Initialize DataTables only for tables that opt in.
        var tables = root.querySelectorAll(
            'table[data-datatables="true"]'
        );

        for (var k = 0; k < tables.length; k++) {
            var table = tables[k];

            if (table.getAttribute("data-summary-report-datatables-ready")) {
                continue;
            }

            if (!table.querySelector("thead") || !table.querySelector("tbody")) {
                continue;
            }

            if (window.jQuery && jQuery.fn.DataTable) {
                jQuery(table).DataTable();
                table.setAttribute("data-summary-report-datatables-ready", "true");
            }
        }
    }


    if (typeof Behaviour !== "undefined" && Behaviour.specify) {
        Behaviour.specify(".summary_report_tabs", "summary_report_tabs", 0, initTabs);
        Behaviour.specify(".summary_report_accordion", "summary_report_accordion", 0, initAccordion);
    }
    if (document.readyState === "loading") {
        document.addEventListener("DOMContentLoaded", function () {
            initAll(document);
        });
    } else {
        initAll(document);
    }
})();
