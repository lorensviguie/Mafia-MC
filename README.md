# Le Repas de la Mafia (plugin Paper 1.21)

Mini-jeu Minecraft à rôles cachés pour 6 à 20 joueurs, environ 15 minutes.
Un dîner chez le Parrain dans une villa italienne : personne ne peut se taper,
seuls quelques rôles tuent, chacun d'une seule façon. La partie suit les plats du
repas et se termine au départ de la soirée, avec un écran de révélation.

Le game design de référence est le récap « partie à 12 joueurs (v2) ».

## Compiler

Il faut Java 21.

```bash
./gradlew build
```

Le plugin sort dans `build/libs/mafia-mc-<version>.jar`. Copie-le dans le dossier
`plugins/` d'un serveur **Paper 1.21.4 ou plus**.

## Le resource pack (décor, cadavres, interface)

Le plugin envoie lui-même un resource pack à chaque joueur qui se connecte : **personne n'a rien à installer**.
Il ajoute :

- **des cadavres** : quand un joueur meurt, son corps en costume reste allongé là où il est tombé
  (avec sa tête, une flaque de sang sauf poison ou strangulation, et son nom si les morts sont annoncées) jusqu'à la fin de la partie ;
- **du décor 3D** sur les tables de la villa : assiettes de pâtes, verres et bouteilles de Malbec, chandeliers,
  cendriers et cigares, jetons de poker, liasses de billets, téléphone et revolver dans le bureau du Parrain ;
- **une interface plus soignée** : carte de rôle géante à l'annonce des rôles, icônes de camp et d'horloge dans le tableau,
  menus de choix de cible façon table de poker, sprites dédiés pour tous les objets de rôle (fiole, pistolet, corde, insigne…).

| Modèles 3D | Interface |
|---|---|
| ![Modèles](docs/pack/apercu-modeles.png) | ![Interface](docs/pack/apercu-interface.png) |

**Ambiance sonore et visuelle** (section `ambiance` de `config.yml`, ou `/mafia config`) : toutes les musiques
et tous les bruits sont composés par `tools/pack/sounds.py` (synthèse, aucun sample extérieur, donc libres de droits).

| Moment | Ce qu'on entend et voit |
|---|---|
| Salle d'attente | sept morceaux tirés au hasard, jamais deux fois le même de suite (`lobby.musique`) |
| Apéritif, entrée, plat, dessert | trois morceaux par moment : lounge, bossa et swing ; valse, sérénade et tarentelle ; tango et jazz noir ; nocturne au piano |
| Départ, coupure de courant | suspense, battements de cœur et cordes dissonantes |
| Pièces à ambiance | la musique s'y tait ; un autre morceau commence quand on en ressort |
| Dans chaque pièce | brouhaha à la salle à manger, au bar et au casino ; cuves de la bodega ; pendule du hall ; friture en cuisine ; gouttes dans la cave ; feu au salon, au fumoir, à la bibliothèque et au bureau ; grillons et lucioles dehors ; vent dans les vignes |
| Events | cloche du dîner, verres qui trinquent (toasts), coup de théâtre et éclaboussure à chaque mort, courant qui saute puis revient, sirènes de la descente de police |
| Dessert | un orage éclate (pluie, éclairs au loin, sans dégâts), si la météo aléatoire est désactivée |
| Révélation | montée orchestrale finale |

**Réglages** (`resource-pack` dans `config.yml`) : le pack est servi par un petit serveur web intégré, sur le port **8165**.
Ce port doit être joignable par les joueurs : avec Docker, ajoute `- "8165:8165"` aux `ports` ; pour des amis à distance,
ouvre-le aussi sur ta box. L'adresse donnée aux joueurs est celle qu'ils ont tapée pour rejoindre le serveur
(change `hote` si besoin, ou mets un lien direct vers le zip dans `url-publique`).

**Commandes** :
- `/mafia admin decor` pose les objets sur les tables d'une villa déjà construite (`/mafia admin villa` le fait tout seul) ; `decor retirer` les enlève.
- `/mafia admin cadavre` pose un cadavre de test à tes pieds ; `cadavre retirer` l'enlève.
- `/mafia admin pack` te renvoie le pack.

**Modifier le pack** : tout est dessiné par `tools/pack/generate.py` (pixel art et modèles en cubes).
Lance `python3 tools/pack/generate.py` (il faut Pillow, numpy et ffmpeg), puis recompile : Gradle range `src/main/pack` dans le jar.

## Le chat vocal de proximité (Simple Voice Chat)

Le jeu se joue à la voix : on entend les invités autour de soi, comme à un vrai dîner.
Le vocal passe par [Simple Voice Chat](https://modrinth.com/plugin/simple-voice-chat), gratuit et hébergé sur ton serveur.
C'est **le seul ajout à installer côté joueurs** : le mod ne se lance pas dans un navigateur.

**Sur le serveur**
1. Télécharge la version **Bukkit/Paper** de Simple Voice Chat (même version de Minecraft que le serveur) et mets-la dans `plugins/`.
2. Ouvre le port **UDP 24454** : avec Docker, ajoute `- "24454:24454/udp"` aux `ports` ; pour des amis à distance, ouvre-le aussi sur ta box.
3. Au premier démarrage, Simple Voice Chat crée `plugins/voicechat/voicechat-server.properties`. Conseillé :
   `max_voice_distance=24` (au moins `vocal.distance`) et `enable_groups=false`.

Sans le plugin Simple Voice Chat, le jeu marche comme avant, simplement sans vocal.

**Chez chaque joueur** (une seule fois) : installer [Fabric](https://fabricmc.net/use/installer/) pour la même version de Minecraft,
puis mettre le mod Simple Voice Chat (version Fabric) dans le dossier `mods`. Touche **V** pour les réglages du micro.
Ceux qui n'ont pas le mod reçoivent un message avec le lien en arrivant.

**Règles pendant une partie** (section `vocal` de `config.yml`) :

| Qui | Entend qui |
|---|---|
| Vivants | les vivants à 20 blocs ou moins (`distance`) ; 6 blocs pendant la coupure de courant (`distance-coupure`) ; 4 blocs en chuchotant |
| Morts et arrêtés | uniquement les autres fantômes, partout dans la villa, sans distance ; ils entendent aussi les vivants autour d'eux (`morts-entendent-vivants`) |
| Prisonniers | uniquement les autres prisonniers ; les vivants ne les entendent plus |

Les groupes privés de Simple Voice Chat sont bloqués pendant la partie. Dans la salle d'attente, le vocal marche normalement.

**Pour les développeurs** : `plugin.voice().jail(uuid)` / `release(uuid)` mettent un joueur dans le canal de la prison.

## La villa toute prête : `/mafia admin villa`

Le plugin sait construire lui-même la villa, la **Finca Don Vittorio** : un grand domaine viticole à flanc de
colline, au pied des Andes, sur **trois niveaux** reliés par des escaliers de pierre. La commande pose tous les
blocs **et remplit `arena.yml`** : pièces, points et passages secrets sont prêts, il n'y a rien à régler à la main.

1. Utilise de préférence un monde plat dédié (`/difficulty peaceful` conseillé : le domaine est grand et
   les monstres apparaîtraient la nuit).
2. Place-toi là où tu veux le **coin nord-ouest** du domaine, debout sur le sol.
3. `/mafia admin villa` affiche la zone qui sera remplacée : 180 blocs vers l'est, 160 vers le sud,
   40 vers le nord (montagnes en décor), de 8 blocs sous tes pieds à 64 au-dessus.
4. `/mafia admin villa confirmer` lance la construction (quelques secondes, par étapes pour ne pas
   geler le serveur), puis te téléporte dans le hall. `/mafia admin check` doit répondre que la villa est prête.

| Plan | |
|---|---|
| Vue d'ensemble | ![Vue 3D](docs/villa/vue-3d.png) |
| Vue du ciel avec les pièces | ![Vue du ciel](docs/villa/vue-ciel.png) |
| Haut : la villa et la terrasse | ![Villa](docs/villa/vue-3d-villa.png) |
| Haut : rez-de-chaussée de la villa | ![Haut](docs/villa/plan-haut.png) |
| Haut : étage de la villa | ![Étage](docs/villa/plan-haut-etage.png) |
| Milieu : pavillon de dégustation et bodega | ![Milieu](docs/villa/vue-3d-milieu.png) |
| Milieu : plan | ![Milieu](docs/villa/plan-milieu.png) |
| Bas : vignes, casona, entrée | ![Bas](docs/villa/plan-bas.png) |
| Souterrain : cave et tunnels | ![Souterrain](docs/villa/plan-souterrain.png) |

**Où est quoi**

- **En bas, à l'entrée** (on arrive par le portail sud) : poste de sécurité (mur d'écrans des caméras,
  pièce `securite`), parking, grandes vignes avec la cabane de vendange (`vignoble`), deux miradors de gardes,
  et la **casona**, une vieille maison de pierre qui abrite le **fumoir** (fermé à clé).
- **Au milieu** : le **pavillon de dégustation** (salle à manger, cuisine, bar, belvédère en bois), un jardin à
  fontaine, et la **bodega** en brique : salle des cuves (`production`) avec sa passerelle, chai à barriques
  et **garage** (camion, Ferrari, trappe en fer). Plus de vignes à l'est et un poste de garde.
- **En haut** : la **villa** (rez-de-chaussée : hall sur deux niveaux, salon, salle de bain, salon de musique,
  billard ; étage : bibliothèque, salle secrète, bureau du Parrain, chambre), la **terrasse** (piscine, asado,
  pergola, bar de la piscine, grotte), la vigne du plateau et un poste de garde devant la villa.
- **Sous la villa** : la **cave** (fermée à clé), par l'escalier du hall, et à côté la **prison** (4 cellules,
  on n'y entre qu'en y étant envoyé ; une grille dans le mur de la cave laisse voir le couloir).
- Des caméras de surveillance sont posées sur les bâtiments principaux. Sept d'entre elles se regardent depuis
  le mur d'écrans du poste de sécurité (voir plus bas).

**Caméras, météo et prison** (sections `cameras`, `meteo` et `prison` de `config.yml`) :

- **Caméras de sécurité** : clic droit sur le mur d'écrans du poste de sécurité, à l'entrée, puis choix d'une
  caméra (portail, parking, grand escalier, hall, terrasse, jardin du pavillon, chai du Marchand). On voit par
  l'œil de la caméra 15 s (accroupis-toi pour revenir) ; un mannequin à ta tête garde ta place devant les écrans.
  Les caméras balayent lentement de gauche à droite, et les étages, la cave, le fumoir, la cuisine, le bar,
  la salle à manger, les vignes et les passages n'en ont pas : ce sont les angles morts. Écrans noirs pendant la coupure.
- **Météo** tirée au hasard à chaque soirée, et qui ne joue que dehors : **orage** (pluie et éclairs
  au loin), **brouillard** (on ne voit que ce qui est éclairé) ou **pleine lune** (l'Obscurité reste, sauf si `meteo.enleve-obscurite`).
  `meteo.forcee` impose une météo. Elle remplace l'orage du dessert.
- **Prison** : au 2e avertissement, 1 min en cellule au sous-sol (pas de mission à rater pendant ce temps),
  puis retour là où on était avec 1 avertissement. Tout le monde sort au départ de la soirée.

Caméras et prison ont besoin des nouveaux points de la villa : refais `/mafia admin villa` une fois.

**Les events obligatoires traversent tout le domaine.** Trajets à pied mesurés sur le plan :

| Trajet | Distance | En marchant |
|---|---|---|
| salon (haut) → salle à manger (milieu) | ~70 blocs | ~17 s |
| salle à manger → cave (haut, sous la villa) | ~105 blocs | ~24 s |
| cave → fumoir (bas) | ~185 blocs | ~43 s |
| fumoir → hall (haut) | ~165 blocs | ~38 s |

**La nuit** : chaque chemin du domaine est bordé de réverbères et toutes les pièces, couloirs et porches ont des
lanternes, posés automatiquement par le générateur pour qu'aucun pas sur un chemin ne descende sous la lumière 7.
Hors des chemins (vignes, pelouses), il fait noir exprès. Treize cachettes de **lampes torches** sont écrites dans
`arena.yml` (liste `lampes`) : grotte, bar de la piscine, billard, chambre, cave, garde-manger, chai, poste de garde,
cabane de vendange, casona, mirador, guérite de l'entrée et allée des oliviers.

| ![Vue de nuit](docs/villa/vue-nuit.png) |
|---|

**Les passages secrets** (clic droit près de la porte cachée)

| Passage | Côté A | Côté B | Couloir |
|---|---|---|---|
| `bibliotheque-bureau` | étagère sculptée de la bibliothèque | panneau de bois du bureau | salle secrète des archives, où est caché le **registre** |
| `cave-garage` | gros fût dans le mur est de la cave | trappe en fer au sol du garage de la bodega | tunnel des contrebandiers, sous la colline |
| `fumoir-terrasse` | étagère sculptée du fumoir | la grotte au fond de la terrasse | très long tunnel sous tout le domaine |

**Les cachettes du code** : le tableau de la bibliothèque, un fût au fond de la cave, la boîte à gants
près de la Ferrari dans le garage.

Le plan est décrit dans `src/main/java/fr/lorens/mafiamc/villa/VillaPlan.java` : on peut y changer une pièce,
puis relancer la commande.

`/mafia admin villa reparer` (aussi depuis la console) refait seulement les escaliers retouchés du plan, sans reconstruire.

## La salle d'attente : `/mafia admin lobby`

Une salle à part (« l'Antichambre », 35 × 25 blocs) où les joueurs attendent la soirée et reviennent après les
révélations : sol en damier, grande table de 38 couverts avec la place du Parrain, cheminée et fauteuils, petit salon,
bar, cave à vin, et au fond le **tableau des camps** (Mafia, Traîtres, Police, Neutres : objectif et exemples de rôles).

![Salle d'attente](docs/lobby/apercu.png)

1. `/mafia admin lobby` montre où la salle sera posée : **toute seule, à l'écart du domaine** (40 blocs à l'ouest,
   30 blocs en hauteur), sans rien toucher de la villa. `/mafia admin lobby confirmer` la construit et enregistre le point `lobby`.
2. `/mafia admin lobby ici [confirmer]` la pose à ta position à la place, mais refuse si elle empiète sur le domaine.
3. Reconstruire la villa garde la salle et son point. `/mafia admin villa reconstruire confirmer` refait la villa à sa
   place actuelle (utile pour réparer ce qu'une ancienne salle d'attente aurait abîmé).

Dans la salle :
- à la connexion, chaque joueur arrive dans la salle et prend place à table d'office (sauf en créatif/spectateur) ;
- une barre en haut dit combien de joueurs sont à table et combien il en manque ;
- objets de la barre : **à table / se lever** (colorant), **les rôles et les camps** (livre : tous les rôles,
  ceux qui seront en jeu au nombre de joueurs actuel, et les règles), et pour l'hôte une **horloge** pour lancer
  (accroupi + clic droit : forcer dès 2 joueurs) ou suspendre le lancement ;
- dès qu'il y a `joueurs.minimum` invités, un compte à rebours de 45 s démarre (10 s si la table est complète) ;
- personne ne peut se taper, casser ni ouvrir le décor ; après la partie, tout le monde revient à table pour la suivante.

Au lancement, chaque joueur voit son titre puis sa **fiche de rôle** s'ouvre (un livre : rôle et camp, objectif,
pouvoir et objets, ce qu'il sait sur ses alliés, rappels). Il la garde dans sa barre et `/mafia role` la rouvre.
Tout se règle dans les sections `lobby` et `fiche-role` de `config.yml`.

## Préparer une autre villa à la main

Si tu préfères ta propre map, pas besoin de toucher au code : toute la villa se règle en jeu (permission `mafia.admin`, op par défaut)
et s'enregistre dans `plugins/MafiaMC/arena.yml`.

1. **Les pièces** (12) : place-toi dans un coin, `/mafia admin pos1`, va au coin opposé, `/mafia admin pos2`,
   puis `/mafia admin piece <nom>`.
   Noms : `hall`, `salon`, `salle-a-manger`, `cuisine`, `bar`, `cave`, `bureau`, `bibliotheque`,
   `fumoir`, `terrasse` (terrasse et jardin), `garage`, `salle-de-bain`, `vignoble`, `production`,
   `securite`, `chambre`.
2. **Les points** : place-toi à l'endroit voulu puis `/mafia admin point <nom>`.
   | Point | Rôle |
   |---|---|
   | `lobby` | attente avant et après la partie |
   | `accueil` | arrivée des invités (dans le salon) |
   | `hall` | rassemblement de la descente de police |
   | `voiture` | la Ferrari (un minecart apparaît ici), dans le garage |
   | `coffre` | le coffre-fort, dans le bureau |
   | `registre` | le registre de la famille, derrière un passage |
   | `code-tableau`, `code-cave`, `code-voiture` | les 3 parties du code du coffre |
3. **Les passages secrets** (`bibliotheque-bureau`, `cave-garage`, `fumoir-terrasse`) :
   - `zone` : le couloir du passage (avec pos1/pos2), c'est là que le Garde du corps peut étrangler ;
   - `porte-a`, `porte-b` : l'entrée cachée dans chaque pièce (bibliothèque, tableau…) ;
   - `dedans-a`, `dedans-b` : où l'on arrive dans le couloir, côté A et côté B.

   `/mafia admin passage <id> <partie>`. Un clic droit près d'une porte fait passer de l'autre côté,
   si on a le droit (rôle qui connaît le passage, clé du passage, clé ancienne, ou passages ouverts à tous).
   Quand quelqu'un qui a l'accès prend un passage, tout le monde peut le prendre pendant 5 s. De l'intérieur, on peut toujours ressortir.
4. `/mafia admin check` liste ce qui manque. `/mafia admin reload` recharge `config.yml` et `arena.yml`.

## Jouer

- `/mafia join` / `/mafia leave` : s'asseoir à table ou partir.
- `/mafia start` (admin) : lance la soirée avec les inscrits, après un compte à rebours de 5 s. `/mafia start force` permet de tester à partir de 2 joueurs.
- `/mafia stop` (admin) : arrête tout, sans écran de fin.
- `/mafia role` : rouvrir sa fiche de rôle.
- `/mafia indic <joueur>` : l'Inspecteur envoie ses soupçons à l'Agent infiltré.
- `/mafia classement` : le classement entre les soirées (points, victoires, meurtres, titre préféré).

Les pouvoirs passent par un objet de rôle dans l'inventaire (clic droit). Les actions qui tuent,
sabotent ou volent se « canalisent » quelques secondes : il faut rester seul dans la pièce,
sinon l'action est annulée et pourra être retentée.

| Rôle | Objet | Pouvoir |
|---|---|---|
| Femme du Parrain | Fiole de poison | Au bar, entrée ou plat : empoisonne un verre, puis un toast à la famille a lieu 30 s plus tard |
| Cuisinier | Poison du chef | En cuisine, juste avant le plat (5:00 à 7:00) : la victime meurt au service du plat |
| Neveu | Pistolet | Seul dans la cave (clic droit, 5 s) : coupure de courant de 25 s, puis clic droit sur un joueur de la même pièce |
| Garagiste | Explosif, puis clés | Au garage, entrée ou plat : piège la Ferrari, puis donne les clés à un invité (clic droit) qui doit aller la déplacer… et explose |
| Garde du corps | Corde, Passe-partout | Étrangle dans un passage secret ; ouvre les passages à tous pendant 1 min (une fois) |
| Soldat | Clé de la cave | Ouvre la cave à tous, pour le reste de la soirée ; entre dans la prison par la grille de la cave et libère un détenu toutes les 2 min |
| Agent infiltré | Insigne | Au bureau, au dessert : descente de police, tout le monde au hall, il arrête un joueur |
| Inspecteur | Carnet | Au bureau : 1er appel = 3 noms dont l'Agent, 2e appel = le nom exact |
| Cambrioleur | (main) | Clic droit sur les 3 cachettes du code, puis sur le coffre |
| Légiste (Police) | Trousse | Clic droit sur un cadavre : apprend le camp du tueur |
| Brigadier (Police) | Menottes | Une fois : clic droit sur un invité, il part en prison. Rechargeable chez le Marchand |
| Pickpocket (Traîtres) | Gants de velours | Clic droit dans le dos d'un invité : lui vole 2 or, toutes les 90 s |
| Police ou Traîtres | (main) | Le premier camp qui réunit 5 pages lit le registre : 2 noms dont celui du Parrain |
| Consigliere | — | Apprend un membre de la Mafia à chaque event obligatoire où il est présent (1 au plus jusqu'à 6 joueurs, 2 jusqu'à 10, 3 jusqu'à 14, 4 au-delà) |
| Comptable | — | Connaît les autres Traîtres dès le début |
| Médecin (Mafia) | Antidote | Au bar ou en cuisine : immunise un invité (ou lui-même) contre le poison. Il peut changer d'invité tant qu'il n'a sauvé personne ; le premier sauvetage épuise son pouvoir |
| Veilleur de nuit (Mafia) | Talkie-walkie, lampe torche | Au poste de sécurité : les caméras montrent la pièce où se trouve le Parrain (recharge 1 min) |
| Jardinier (Traîtres) | Sécateur | Dans les vignes, personne à moins de 12 blocs, cible sans lampe : clic droit sur elle |
| Paparazzi (Neutre) | Appareil photo | Photographier un mort de moins de 45 s (à moins de 8 blocs) ; gagne s'il a sa photo et survit |
| Amant (Neutre) | Rose rouge | Une âme sœur tirée au hasard (qui ne le sait pas) ; une fois, offre-lui la rose (clic droit) : elle échappe à la prochaine mort. Gagne si elle survit |
| Usurpateur | Masque | Une fois, clic droit sur un cadavre : apprend le rôle du mort. Rechargeable chez le Marchand |
| Taupe (Mafia) | | Lit le chat secret des Traîtres et y écrit, sans pseudo |
| Faussaire (Mafia) | Faux papiers | Une fois : fait passer un invité pour le Parrain dans le registre et les exposés ou la lettre. Clic droit sur les pages du registre pour les corrompre : un camp qui lit le registre avec 3 pages corrompues obtient 4 noms, sans aucun Traître |
| Portier (Mafia, puis neutre) | Liste des invités, dague | A un modèle dans la famille. Premier à valider un event obligatoire (ou dans les 5 s), il apprend combien de meurtres un invité a commis. Si son modèle est tué, il devient neutre et gagne en tuant l'assassin (une dague, un seul essai) |
| Parrain | Exposés | Un exposé à chaque event obligatoire où il est présent (2 au plus, `roles.parrain.exposes`) : clic droit, il choisit un invité et lit 3 rôles, dont le sien |

Composition : Police (Agent + Inspecteur) à partir de 7 joueurs, Cambrioleur à partir de 9, Amant à partir de 13,
Traîtres = 25 % des joueurs (au moins 2). Au-delà des rôles prévus, la Mafia reçoit des Soldats
et les Traîtres des Complices (sans pouvoir de mort). À 12 joueurs on retrouve exactement
le récap : 6 Mafia, 3 Traîtres, 2 Police, 1 Cambrioleur.

### Indices, toast final et titres

- **Découvrir un mort** : une mort n'est annoncée que quand un invité fait un clic droit sur le corps. Le voir ne suffit pas.
- **Indices sur les cadavres** : clic droit sur un corps pour le fouiller (une fois par corps). On trouve
  un verre (poison), une douille (balle), une clé calcinée (Ferrari), un bout de corde (étranglement)
  ou des feuilles de vigne (sécateur). L'indice dit comment, jamais qui.
- **Toast final** : au départ, le Parrain reçoit le verre du toast et doit le lever (clic droit) dans le hall
  avant la fin, sinon la Mafia perd. Les Traîtres vivants reçoivent une seule balle pour eux tous :
  pendant les 15 s qui suivent le toast, ils peuvent tirer sur quelqu'un du hall. S'ils tuent le Parrain, ils gagnent.
- **Titres et classement** : à la fin, des titres sont décernés (Empoisonneur, Gâchette facile, Meilleur menteur,
  Régicide, Don intouchable, Fin limier, Fouineur, Cœur fidèle, Première victime) et les points sont gardés
  dans `stats.yml` (victoire 3, meurtre 1, survie 1, titre 1). Le titre préféré s'affiche à l'arrivée à table.

## La nuit

La soirée commence au coucher du soleil et l'heure avance jusqu'à minuit (`nuit` dans `config.yml`).

- **On voit bien jusqu'à une dizaine de blocs, puis plus rien** : partout, dès la tombée de la nuit (effets Obscurité et
  Vision nocturne, infinis et invisibles). Astuce : dans Options > Accessibilité, mettre « Effets d'obscurité » à 0 %
  enlève la pulsation de l'Obscurité sans enlever le brouillard.
- **Les luminaires** de la villa (lanternes, lampes, torches, shroomlights…) sont repérés tout seuls au début de la partie.
  **Clic droit sur un luminaire pour l'éteindre ou le rallumer** : une lanterne éteinte reste visible, sombre, et se rallume
  d'un nouveau clic. Pratique pour préparer un mauvais coup… ou se cacher.
- **Les lampes torches** apparaissent au hasard dans les cachettes de `arena.yml` (`/mafia admin lampe` pour en ajouter).
  Tenue en main, une lampe éclaire autour du joueur (tout le monde voit sa lumière). À sa mort, il la laisse tomber.
- **La coupure du Neveu** éteint tous les luminaires (après un dernier vacillement) et **tout le monde a l'effet Cécité,
  sauf le Neveu**, qui garde la vue de nuit.
  Pendant la coupure, impossible de rallumer quoi que ce soit. Quand le courant revient, les lumières se rallument par vagues.
- Si le serveur s'arrête en pleine partie, les luminaires éteints sont remis en place au redémarrage (`lumieres-eteintes.yml`).

## Le Marchand et l'or

Un Marchand (PNJ villageois) est caché au fond du chai à barriques de la bodega (point `marchand` de `arena.yml` ;
`/mafia admin point marchand` pour le déplacer, sinon il s'installe à l'accueil sur une autre carte).
Chaque mission solo réussie rapporte **2 or**, chaque présence à un event obligatoire **1 or**.
Clic droit sur le Marchand pour ouvrir sa boutique (fermée pendant les events) :

| Objet | Prix | Effet |
|---|---|---|
| Revolver | 10 | 2 en vente par soirée. 1 balle, sur un joueur à moins de 8 blocs et en vue. Le tir s'entend partout, le tireur brille 30 s |
| Deuxième usage | 7 | Recharge un pouvoir à usage unique déjà utilisé (Femme, Cuisinier, Neveu, Garagiste, Garde, Médecin, Agent, Jardinier, Usurpateur, Brigadier) |
| Lampe torche | 3 | La même que celles cachées dans la villa (2 max) |
| Gilet pare-balles | 8 | Survit à une balle (revolver ou pistolet du Neveu) |
| Pot-de-vin | 3 | Efface un avertissement de mission ratée |
| Passe pour la cave | 2 | Ouvre la cave pour soi seul pendant 30 s |
| Jeton de téléphone | 5 | 1 seul par soirée. Au bureau, seul : appel anonyme, puis la rumeur écrite dans le chat est envoyée à tous sans le nom |

Tout se règle dans `marchand` de `config.yml` ou dans `/mafia config` → bouton émeraude « Le Marchand et l'or » :
or gagné, prix, nombre d'achats max par joueur (0 = retiré de la vente), stock de la soirée (0 = illimité), qui peut acheter le revolver, portée, brillance du tireur.

## Les trouvailles

Elles sont cachées à des endroits tirés au hasard à chaque soirée (sections `trouvailles` et `registre` de `config.yml`).
Les objets qui agissent juste en étant sur soi (clés, bouteille, médaillon, indices) vont dans le sac, pas dans la barre.
On les ramasse d'un clic droit ; elles scintillent quand on passe tout près. Un mort laisse les siennes par terre.

- **10 pièces d'or** (2 or chacune), dans les coins où les missions ne mènent pas.
- **Une lettre compromettante** : on choisit un invité et on obtient 3 rôles, dont le sien.
- **La chasse au trésor** : avec la pelle et la carte, on déterre une clé dans les vignes. Elle ouvre le vieux coffre de la cave,
  qui contient toujours un pistolet à silencieux (une seule balle, sans bruit).
- **Une bouteille millésimée**, sous terre : en vie dans le hall avec elle à la fin du toast, elle vaut 2 points au classement.
- **Une clé pour chaque passage secret**, dans trois pièces différentes : celui qui la porte peut ouvrir ce passage.
- **Les pages du registre** (9) : le premier camp, Police ou Traîtres, qui en réunit 5 peut lire le registre, une seule fois.

**Échanger de l'or** : dans le hall d'entrée seulement, clic droit sur un invité sans objet de rôle en main.

Le Marchand vend une cloche d'alarme (15 or) qui téléporte tous les invités dans le hall, une fois, hors des events.
Il vend aussi un indice sur le revolver des vignes (3 or), la pelle et la carte au trésor (10 or chacun), tant que
personne ne les a trouvés. Dans le hall, un clic droit sur un invité permet de lui donner de l'or ou un objet qui n'est pas
lié à un rôle.

## Le bar, le casino et les énigmes

- **Le bar** : clic droit sur un alambic (bar, salle à manger, bureau, fumoir, casino) pour prendre un cocktail à effet ou un
  cigare qui fume. C'est gratuit : 2 cocktails et 2 cigares par invité. Deux verres en 90 s et la tête tourne.
- **Le casino** (salle à droite du hall) : roulette, machine à sous et barillet. La maison arrête un joueur qui a gagné 10 or.
- **Les énigmes** des passages secrets : le code du registre (Police et Traîtres), la suite des contrebandiers dans le tunnel
  du garage (Mafia : 3 or et le nom d'un invité loyal), les cristaux du tunnel du jardin (pour tous : le miroir de la Madone au premier, qui révèle à tous le camp d'un mort d'un clic sur son corps,
  4 or aux suivants).

Sections `bar`, `casino` et `enigmes` de `config.yml`. Sur une villa déjà construite : `/mafia admin villa reparer`.

## Régler la partie : `/mafia config`

Un menu coffre (permission `mafia.admin`) :

- **En haut, les rôles** : en composition automatique, un clic active ou désactive un rôle (le Parrain est obligatoire) ;
  en composition manuelle, clic gauche / droit pour régler le nombre de chaque rôle.
- **Le bouton de mode** passe de la composition automatique à la manuelle.
- **En bas, les réglages** : joueurs minimum, temps pour rejoindre un event, fréquence et durée des missions,
  sanctions, nombre de lampes torches, durée de la coupure, partie de nuit, règles de victoire… (clic gauche +, clic droit −, Maj ×5).
- **Le livre** montre la composition de la table pour les joueurs inscrits ; **le bloc d'émeraude** lance la soirée.

Tout est enregistré dans `config.yml`.

## Ce que voit le joueur

- **Le tableau à droite** : son rôle, le plat en cours et le temps restant, sa mission (pièce et secondes),
  le prochain event (nom, pièce, compte à rebours), ses avertissements et l'état de son pouvoir.
- **La barre d'action** (au-dessus de l'inventaire) : une flèche vers la pièce de la mission, la distance,
  « ▲ monte » / « ▼ descends » si c'est à un autre étage, puis « ✔ Tu y es » une fois sur place.
- **Un faisceau** de particules au-dessus de la pièce visée : jaune pour une mission solo, rouge pour un event obligatoire.
  Seul le joueur concerné le voit.
- **Les passages secrets** : leurs entrées et sorties sont marquées de particules violettes et d'une étiquette
  « ✦ Passage secret vers… », **seulement** pour ceux qui peuvent les ouvrir (Garde du corps, porteur de la clé ancienne,
  tout le monde pendant l'ouverture des passages). Près d'une entrée, la barre d'action dit « Clic droit : passage secret vers… ».
- **Les points utiles au rôle** (parties du code et coffre pour le Cambrioleur, registre pour la Police) sont marqués en bleu.
- **Les events obligatoires** (toast, services, départ) : rappel 15 s avant, grand titre au début, boss bar rouge
  avec le compte à rebours, puis la liste publique des absents.

- Le **plan du domaine** (carte) suit le joueur et montre sa mission ; clic droit pour changer de niveau (`plan-du-domaine`).
- La **barre de mission** en haut : quoi faire, où, et le temps restant. Les horaires se lisent sur l'heure de la soirée.
- Une **mission à deux** par soirée, à 8:30 (`missions.duo`) : 10 s ensemble dans la même pièce, seuls les absents ont un avertissement.
- Le **chat écrit est coupé** (`chat.coupe`). Les Traîtres ont un chat secret sans pseudo, où l'Agent infiltré et la Taupe
  lisent et écrivent aussi (`chat.traitres`).
- Les **fantômes** voient les vivants en surbrillance (`regles.fantomes-voient-vivants`).

## Missions ratées : les sanctions

Chaque mission solo ou event obligatoire raté donne un **avertissement** :

1. 1er : le joueur **brille 30 s** (tout le monde le voit à travers les murs) ;
2. 2e : il brille et il est **ralenti 15 s** ;
3. 3e : le Parrain l'**expulse de la soirée** (il est éliminé et devient fantôme ; si c'est le Parrain lui-même, les Traîtres gagnent).

Après chaque event obligatoire, les absents sont annoncés à tout le monde. Tout se règle dans la section `sanctions`
de `config.yml` (`expulsion-a: 0` pour ne jamais expulser).

Les missions solo et la pièce de chaque event obligatoire sont aussi dans `config.yml`
(`missions.liste` et `rassemblements`), pour les adapter à la carte sans toucher au code.

## Choix par défaut (modifiables dans `config.yml`)

Les questions ouvertes du game design ont reçu une réponse par défaut, à valider :

| Question | Défaut | Clé |
|---|---|---|
| La Mafia doit-elle aussi tuer tous les Traîtres ? | Non : Parrain vivant et libre suffit ; tuer tous les Traîtres donne une « victoire totale » | `regles.mafia-doit-tuer-tous-les-traitres` |
| Mauvaise arrestation = la Police perd ? | Oui, et l'Agent est démasqué devant tout le monde | `regles.police-perd-si-mauvaise-arrestation` |
| Les morts et arrêtés deviennent fantômes ? | Oui, spectateurs, ils ne parlent qu'entre fantômes | `regles.fantomes-spectateurs` |

Autres choix faits pour combler le game design :

- La cave et le fumoir sont **fermés à clé** jusqu'à leur ouverture (livraison du vin ou clé du Soldat, partie de cartes), puis restent ouverts.
- À 6:00, un **revolver** est caché au pied d'un cep dans les vignes du bas : le premier qui le trouve le garde.
  Les passages secrets permettent d'y entrer quand même.
- La partie de cartes donne la **clé ancienne** au premier joueur qui entre au fumoir. Une mission réussie
  a aussi 10 % de chance de la donner, tant que personne ne l'a trouvée.
- Une mission solo est donnée à 1:00 puis toutes les 2:30 (environ 4 par partie, 2 min pour la faire), jamais juste avant un event obligatoire ; il faut rester 3 s dans la pièce. On a 60 s pour rejoindre un event obligatoire.
- Les morts sont annoncées à tous (nom et pièce, sans la cause), la cause est révélée à la fin.
- Le Cambrioleur doit être dans le hall à 15:00 pour repartir avec le butin.
- Un joueur qui se déconnecte compte comme parti ; si c'est le Parrain, les Traîtres gagnent.

Tous les horaires (déroulé du repas, fenêtres des pouvoirs, durées) sont dans `config.yml`.
