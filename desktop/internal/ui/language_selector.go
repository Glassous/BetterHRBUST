package ui

import (
	"github.com/Glassous/BetterHRBUST/core/i18n"
	"github.com/Glassous/BetterHRBUST/desktop/internal/app"
	"github.com/egoist/mygo/ui"
	md3e "github.com/imicola/mygo-md3e"
)

type languageSelectorOptions struct {
	Label    string
	MinWidth float32
	Compact  bool
}

// buildLanguageSelector renders a full selectable dropdown/menu listing all
// supported language options from i18n.OptionsForLocale(s.Locale()) using
// single-language labels. It is intentionally NOT a binary toggle.
func buildLanguageSelector(c *ui.Context, s *app.State, key string, opts ...languageSelectorOptions) ui.Element {
	var opt languageSelectorOptions
	if len(opts) > 0 {
		opt = opts[0]
	}
	label := opt.Label
	if label == "" {
		label = s.T("language.label")
	}
	minW := opt.MinWidth
	if minW <= 0 {
		if opt.Compact {
			minW = 196
		} else {
			minW = 240
		}
	}

	options := i18n.OptionsForLocale(s.Locale())
	choices := make([]md3e.SelectChoice[string], 0, len(options))
	for _, o := range options {
		choices = append(choices, md3e.SelectChoice[string]{
			Value: o.Code,
			Label: o.NativeLabel,
		})
	}
	selected := s.LanguagePreference()
	variant := md3e.TextFieldOutlined
	if opt.Compact {
		variant = md3e.TextFieldFilled
	}
	return md3e.Select(c.Key(key), &selected, choices, md3e.SelectOptions[string]{
		Label:   label,
		Variant: variant,
		OnChanged: func(code string) {
			s.SetLanguage(code)
		},
	}).MinWidth(minW)
}
