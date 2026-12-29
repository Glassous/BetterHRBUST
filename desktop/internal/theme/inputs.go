package theme

import (
	"github.com/egoist/mygo/ui"
	md3e "github.com/imicola/mygo-md3e"
	"github.com/imicola/mygo-md3e/tokens"
)

// TextInputOptions 配置圆角文本输入框与多行文本域。
type TextInputOptions struct {
	Label          string
	Placeholder    string
	LeadingIcon    md3e.IconDraw
	TrailingIcon   md3e.IconDraw
	TrailingLabel  string
	OnTrailing     func()
	SupportingText string
	ErrorMessage   string
	Error          bool
	ReadOnly       bool
	Password       bool
	Disabled       bool
	Height         float32
	MaxLength      int
	OnChanged      func(string)
	OnSubmitted    func(string)
}

const (
	textInputRadius = 14
	textInputHeight = 44
	textAreaHeight  = 120
)

// TextInput 构建圆角单行输入框（替代 md3e.TextField 的固定 4 DIP 圆角）。
func TextInput(c *ui.Context, key string, value *string, opts TextInputOptions) ui.Element {
	return buildTextInput(c, key, value, opts, false)
}

// TextArea 构建圆角多行文本域。
func TextArea(c *ui.Context, key string, value *string, opts TextInputOptions) ui.Element {
	return buildTextInput(c, key, value, opts, true)
}

func buildTextInput(c *ui.Context, key string, value *string, opts TextInputOptions, multiline bool) ui.Element {
	th := md3e.CurrentTheme(c)
	cs := th.Colors

	height := float32(textInputHeight)
	if multiline {
		height = textAreaHeight
	}
	if opts.Height > 0 {
		height = opts.Height
	}

	borderColor := cs.OutlineVariant
	if opts.Error {
		borderColor = cs.Error
	}
	background := cs.SurfaceContainerLow
	if opts.Disabled {
		background = cs.SurfaceContainerHigh
	}
	ink := cs.OnSurface
	if opts.Disabled {
		ink = cs.OnSurfaceVariant
	}

	var input ui.Element
	var field ui.Element
	column := ui.Column(c.Key(key)).FillWidth().MinWidth(0).Gap(2)
	column.Children(func() {
		if opts.Label != "" {
			md3e.LabelText(c, opts.Label, md3e.TextOptions{
				Role:       tokens.LabelSmall,
				Emphasized: true,
				Color:      cs.OnSurfaceVariant,
				MaxLines:   1,
			})
		}

		field = ui.Row(c.Key(key+"-field")).
			FillWidth().
			Height(height).
			Background(background).
			Border(1, borderColor).
			Radius(ScaledRadius(c, textInputRadius)).
			Clip().
			Gap(8)
		if multiline {
			field.Padding(10, 12, 10, 12).AlignItems(ui.Start)
		} else {
			field.Padding(0, 12, 0, 12).AlignItems(ui.Center)
		}
		field.Children(func() {
			if opts.LeadingIcon != nil {
				iconColor := cs.OnSurfaceVariant
				ui.Box(c).Size(20, 20).Shrink(0).AlignSelf(ui.Center).Draw(func(p *ui.Painter, r ui.Rect) {
					opts.LeadingIcon(p, r, iconColor)
				})
			}

			if multiline {
				input = ui.TextAreaBase(c.Key(key+"-input"), value)
			} else {
				input = ui.TextInputBase(c.Key(key+"-input"), value)
			}
			input.Grow(1).MinWidth(0).TextColor(ink).CaretColor(cs.Primary)
			if opts.Label != "" {
				input.Label(opts.Label)
			}
			if opts.Placeholder != "" {
				input.Placeholder(opts.Placeholder)
			}
			if opts.Placeholder != "" {
				input.PlaceholderColor(cs.OnSurfaceVariant)
			}
			if opts.Password && !multiline {
				input.Password()
			}
			if opts.ReadOnly {
				input.ReadOnly(true)
			}
			if opts.Disabled {
				input.Disabled(true)
			}
			if opts.MaxLength > 0 {
				input.MaxLength(opts.MaxLength)
			}

			if opts.TrailingIcon != nil {
				label := opts.TrailingLabel
				if label == "" {
					label = "操作"
				}
				button := md3e.IconButton(c.Key(key+"-trailing"), label, opts.TrailingIcon, md3e.IconButtonOptions{
					Variant:  md3e.IconButtonStandard,
					Size:     tokens.SizeXS,
					Disabled: opts.Disabled,
				})
				if button.Clicked() && opts.OnTrailing != nil {
					opts.OnTrailing()
				}
			}
		})

		// 聚焦态使用主色边框，与 MD3E 的焦点高亮一致。
		if input.FocusWithin() {
			field.Border(1, cs.Primary)
		}

		help := opts.SupportingText
		helpColor := cs.OnSurfaceVariant
		if opts.Error {
			helpColor = cs.Error
			if opts.ErrorMessage != "" {
				help = opts.ErrorMessage
			}
		}
		if help != "" {
			md3e.LabelText(c, help, md3e.TextOptions{
				Role:  tokens.LabelSmall,
				Color: helpColor,
			})
		}
	})

	if opts.OnChanged != nil && input.Changed() {
		opts.OnChanged(*value)
	}
	if opts.OnSubmitted != nil && input.Submitted() {
		opts.OnSubmitted(*value)
	}
	return column
}
