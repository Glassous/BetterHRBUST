package theme

import (
	"github.com/egoist/mygo/ui"
	"github.com/imicola/mygo-md3e/tokens"
)

// Interface palettes change the complete MD3 color roles, not the scenic
// cover. The chromatic seeds match the Web palette; the graphite variant is
// intentionally achromatic in both modes. Status and course colors stay semantic.
type InterfacePalette struct {
	ID, Label string
	Seed      ui.Color
	Variant   tokens.Variant
}

var InterfacePalettes = []InterfacePalette{
	{"graphite", "石墨灰", ui.Hex("#666666"), tokens.Monochrome},
	{"forest", "松林青", ui.Hex("#147D72"), tokens.TonalSpot},
	{"sand", "暖砂金", ui.Hex("#A27636"), tokens.TonalSpot},
	{"rose", "暮霞玫", ui.Hex("#A65268"), tokens.TonalSpot},
}

func InterfacePaletteByID(id string) (InterfacePalette, bool) {
	for _, p := range InterfacePalettes {
		if p.ID == id {
			return p, true
		}
	}
	return InterfacePalette{}, false
}
