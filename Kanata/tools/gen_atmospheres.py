"""Generates the atmosphere and accent theme overlays.

Edit the tables below, then run from the project root:
    python tools/gen_atmospheres.py app/src/main/res
"""
import sys, os
res = sys.argv[1]
# name: (bg, surface, raised, glowA, glowB, glowStyle, primary, secondary, onPrimary)
DARK = {
 "Midnight":  ("07070C","12121A","1B1B26","FF5533","6E68F0",0,"FF7A59","A5A0FF","14080A"),
 "Aurora":    ("060914","0F1424","181F33","4F7CFF","9B5CF6",1,"FF8266","9DB4FF","14080A"),
 "Sunset":    ("0E0807","1B1210","271A16","FF5A2B","FFB03A",2,"FF7445","FFC46B","1A0A04"),
 "Mist":      ("0F1013","191B1F","23262B","8892A6","A69C92",3,"E8826E","AEB4CC","160A08"),
 "Obsidian":  ("000000","0D0D0D","171717","FFFFFF","8A8A8A",4,"ECE6DA","B9B4AA","0A0A0A"),
 "Ocean":     ("030E17","0A1B28","122737","1E9BD7","1FD1C1",1,"FF8A73","6FD3E8","14080A"),
 "Editorial": ("110F0C","1C1914","27231C","C9A27A","7A5C45",3,"F0714F","D6B48C","180A05"),
}
LIGHT = {
 "Midnight":  ("F3F3F8","FFFFFF","FFFFFF","FF5533","6E68F0",0,"D63A1F","4339C9","FFFFFF"),
 "Aurora":    ("F0F3FC","FFFFFF","FFFFFF","4F7CFF","9B5CF6",1,"D63A1F","3E55C8","FFFFFF"),
 "Sunset":    ("FBF2EC","FFFAF6","FFFFFF","FF5A2B","FFB03A",2,"D1431A","A2620A","FFFFFF"),
 "Mist":      ("F3F4F6","FCFCFD","FFFFFF","8892A6","A69C92",3,"C6492F","565D7A","FFFFFF"),
 "Obsidian":  ("F4F4F4","FFFFFF","FFFFFF","9A9A9A","C8C8C8",4,"1B1B1B","5A5A5A","FFFFFF"),
 "Ocean":     ("EDF5FA","FBFDFE","FFFFFF","1E9BD7","1FD1C1",1,"D0432A","0F6F92","FFFFFF"),
 "Editorial": ("F6F0E6","FFFAF1","FFFDF8","C9A27A","7A5C45",3,"C2411F","7A5A36","FFFFFF"),
}
def items(v, dark):
    bg,sf,rs,ga,gb,gs,p,s,op = v
    tint = ("8C" if dark else "A6")+sf
    static = ("E6" if dark else "E0")+sf
    sheet = ("F2" if dark else "F2")+rs
    hair = "1FFFFFFF" if dark else "14000000"
    return f'''        <item name="kanataBackground">#{bg}</item>
        <item name="kanataBackgroundClear">#00{bg}</item>
        <item name="kanataSurface">#{sf}</item>
        <item name="kanataSurfaceRaised">#{rs}</item>
        <item name="kanataGlowA">#{ga}</item>
        <item name="kanataGlowB">#{gb}</item>
        <item name="kanataGlowStyle">{gs}</item>
        <item name="kanataGlassTint">#{tint}</item>
        <item name="kanataGlassTintStatic">#{static}</item>
        <item name="kanataGlassTintSheet">#{sheet}</item>
        <item name="kanataHairline">#{hair}</item>
        <item name="kanataAccent">#{p}</item>
        <item name="kanataOnAccent">#{op}</item>
        <item name="colorPrimary">#{p}</item>
        <item name="colorOnPrimary">#{op}</item>
        <item name="colorSecondary">#{s}</item>
        <item name="colorSecondaryVariant">#{s}</item>
'''
def write(path, table, dark):
    out = ['<?xml version="1.0" encoding="utf-8"?>\n<!-- Generated: the seven atmospheres. Each is a theme overlay the appearance engine applies on top of\n     Theme.Kanata. The Base.Theme.Kanata.* parents carry the Midnight values so\n     screens that are never overlaid (TV, dialogs with their own theme) still resolve every attribute -->\n<resources>\n']
    out.append('    <style name="Base.Theme.Kanata.Material" parent="Theme.Material3.DayNight">\n'+items(table["Midnight"],dark)+'    </style>\n')
    out.append('    <style name="Base.Theme.Kanata.Leanback" parent="Theme.Leanback">\n'+items(table["Midnight"],dark)+'    </style>\n')
    for k,v in table.items():
        out.append(f'    <style name="ThemeOverlay.Kanata.Atmosphere.{k}" parent="">\n'+items(v,dark)+'    </style>\n')
    out.append('</resources>\n')
    open(path,"w",encoding="utf-8",newline="\n").write("".join(out))
write(os.path.join(res,"values","atmospheres.xml"),LIGHT,False)
write(os.path.join(res,"values-night","atmospheres.xml"),DARK,True)

# Accent overlays: (light primary, dark primary, on-dark)
ACC = {"Vermilion":("D63A1F","FF7A59"),"Indigo":("4339C9","A5A0FF"),"Gold":("9A6400","FFC24B"),"Jade":("0B7A5C","5FD9B1"),"Rose":("C2255C","FF8FB3"),"Ivory":("1B1B1B","ECE6DA")}
for dark,folder in ((False,"values"),(True,"values-night")):
    out=['<?xml version="1.0" encoding="utf-8"?>\n<!-- Generated: accent choices of the Appearance Studio, applied after the atmosphere -->\n<resources>\n']
    for k,(l,d) in ACC.items():
        c = d if dark else l
        on = "14080A" if dark else "FFFFFF"
        out.append(f'    <style name="ThemeOverlay.Kanata.Accent.{k}" parent="">\n        <item name="kanataAccent">#{c}</item>\n        <item name="kanataOnAccent">#{on}</item>\n        <item name="colorPrimary">#{c}</item>\n        <item name="colorOnPrimary">#{on}</item>\n    </style>\n')
    out.append('</resources>\n')
    open(os.path.join(res,folder,"accents.xml"),"w",encoding="utf-8",newline="\n").write("".join(out))
