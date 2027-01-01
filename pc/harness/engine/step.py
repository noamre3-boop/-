"""Runs one block of the model's Python: python step.py <file>. Every tool is there by its name."""
import glob
import importlib.util
import io
import os
import sys
import traceback

HOME = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
sys.path[0] = HOME


def tools():
    """A tool that is broken is named and left out; the others go on working."""
    found = {}
    for path in sorted(glob.glob(os.path.join(HOME, "skills", "*", "tools.py"))):
        name = os.path.basename(os.path.dirname(path))
        if name.startswith("_"):
            continue
        try:
            spec = importlib.util.spec_from_file_location("skill_" + name, path)
            module = importlib.util.module_from_spec(spec)
            spec.loader.exec_module(module)
            found.update({k: v for k, v in vars(module).items() if callable(v) and not k.startswith("_") and getattr(v, "__module__", "") == module.__name__})
        except Exception as e:
            print(f"(skills/{name}/tools.py does not load: {e})")
    return found


def main():
    sys.stdout = sys.stderr = io.TextIOWrapper(sys.stdout.buffer, encoding="utf-8", errors="replace", line_buffering=True)
    with open(sys.argv[1], encoding="utf-8") as f:
        code = f.read()
    space = {"__name__": "__main__", **tools()}
    try:
        exec(compile(code, "step", "exec"), space)
    except SystemExit:
        pass
    except BaseException:
        kind, error, trace = sys.exc_info()
        print("".join(traceback.format_exception(kind, error, trace.tb_next))[-2500:])


if __name__ == "__main__":
    main()
