# Building the OpenGenesis User Manual

Edit the numbered Markdown chapters and the task index in [the guide](../guide.md). The 0.9.0 edition uses [garage and climate screens](../media/0.9.0) and earlier illustrations of shared controls from [the 0.8.1 image archive](../media/0.8.1). They show sample data. A screenshot of a control does not establish vehicle support.

Run the following from the repository root on Windows with Python 3.11+, Node.js 22+ and Edge or Chrome installed. Set `OPENGENESIS_BROWSER` to the browser executable if it is installed elsewhere.

```powershell
python -X utf8 tools/user-manual/build_manual.py
```

The builder checks chapter links and generates the offline site in `.tools/user-manual/dist/html`. It prints both PDFs, checks the desktop and mobile layouts, and copies the PDFs and offline ZIP into this directory. Use `--html-only` to preview text changes without refreshing the downloads.

Before committing, inspect the pages, confirm that the quick start is two pages, extract the ZIP and test search with the network disabled. Keep private account details, location data and vehicle identifiers out of all examples.
