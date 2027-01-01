package wininstall

import "testing"

func TestMergeAndRemovePath(t *testing.T) {
	if updated, changed := mergePath(`C:\Windows\System32;D:\Tools\`, `d:\tools`); changed || updated != "" {
		t.Fatalf("duplicate path should be unchanged: changed=%v updated=%q", changed, updated)
	}
	if updated, changed := mergePath(`C:\Windows\System32;`, `D:\Program Files\BetterHRBUST`); !changed || updated != `C:\Windows\System32;D:\Program Files\BetterHRBUST` {
		t.Fatalf("append failed: changed=%v updated=%q", changed, updated)
	}
	if updated, changed := mergePath("", `D:\BetterHRBUST`); !changed || updated != `D:\BetterHRBUST` {
		t.Fatalf("empty append failed: changed=%v updated=%q", changed, updated)
	}
	if removed, changed := removePath(`C:\A;"d:\Program Files\BetterHRBUST\";C:\B`, `D:\Program Files\BetterHRBUST`); !changed || removed != `C:\A;C:\B` {
		t.Fatalf("remove failed: changed=%v removed=%q", changed, removed)
	}
	if removed, changed := removePath(`C:\A;C:\B`, `D:\Missing`); changed || removed != "" {
		t.Fatalf("missing remove should be unchanged: changed=%v removed=%q", changed, removed)
	}
}

func TestIsManagedProcessName(t *testing.T) {
	for _, name := range []string{"BetterHRBUST.exe", "betterhrbustcli.exe", "BETTERHRBUSTTUI.EXE"} {
		if !isManagedProcessName(name) {
			t.Fatalf("expected managed process name: %s", name)
		}
	}
	for _, name := range []string{"Uninstall.exe", "BetterHRBUST-2.4.0-windows-setup.exe", "explorer.exe"} {
		if isManagedProcessName(name) {
			t.Fatalf("unexpected managed process name: %s", name)
		}
	}
}
