package cli

import (
	"strings"
	"testing"

	"github.com/Glassous/BetterHRBUST/core/store"
)

func TestParseElectiveArgs(t *testing.T) {
	opts, err := ParseElectiveArgs([]string{"list", "--group", "C", "--open-only", "--no-conflict", "--json", "--limit", "10"})
	if err != nil {
		t.Fatalf("unexpected error: %v", err)
	}
	if opts.Subcommand != "list" || opts.Group != "C" || !opts.OpenOnly || !opts.NoConflict || !opts.JSON || opts.Limit != 10 {
		t.Fatalf("unexpected opts: %+v", opts)
	}

	addOpts, err := ParseElectiveArgs([]string{"add", "101", "102", "--dry-run"})
	if err != nil {
		t.Fatalf("unexpected error: %v", err)
	}
	if addOpts.Subcommand != "add" || !addOpts.DryRun || len(addOpts.Args) != 2 {
		t.Fatalf("unexpected addOpts: %+v", addOpts)
	}
}

func TestElectiveAddRejectsJSONMutation(t *testing.T) {
	out, buf := CapturePrinter()
	errOut, _ := CapturePrinter()
	code := runElectiveCommand(ModeCLI, []string{"add", "12345", "--json"}, out, errOut)
	if code != store.ExitError {
		t.Fatalf("expected exit error for --json add, got %d", code)
	}
	if !strings.Contains(buf.String(), "MUTATION_REQUIRES_TTY") {
		t.Fatalf("expected MUTATION_REQUIRES_TTY, got %s", buf.String())
	}
}
