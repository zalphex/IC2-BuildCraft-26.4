from bc_assets import Assets,Legacy,Pack,ROOT
src=Legacy('buildcraft')
pack=Pack(ROOT/'generated/buildcraft','buildcraft')
assets=Assets(src,pack)
assets.generate()
from bc_recipes import Recipes
Recipes(src,pack).generate()
from bc_gui import generate
generate(pack)
import bc_advancements
bc_advancements.generate(src,pack)
import bc_world
bc_world.generate(pack)
pack.save()
print('BuildCraft',len(pack.files),'files')
