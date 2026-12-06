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

## La villa toute prête : `/mafia admin villa`

Le plugin sait construire lui-même la villa, la **Finca Don Vittorio** : un domaine viticole au pied
des Andes (vignes, terrasse avec pergola et piscine, cave à vin voûtée, cour d'honneur avec fontaine).
La commande pose tous les blocs **et remplit `arena.yml`** : pièces, points et passages secrets sont
prêts, il n'y a rien à régler à la main.

1. Utilise de préférence un monde plat dédié (`/difficulty peaceful` conseillé : le domaine est grand et
   les monstres apparaîtraient la nuit).
2. Place-toi là où tu veux le **coin nord-ouest** du domaine, debout sur le sol.
3. `/mafia admin villa` affiche la zone qui sera remplacée : 120 blocs vers l'est, 100 vers le sud,
   40 vers le nord (montagnes en décor), de 10 blocs sous tes pieds à 44 au-dessus.
4. `/mafia admin villa confirmer` lance la construction (quelques secondes, par étapes pour ne pas
   geler le serveur), puis te téléporte dans le hall. `/mafia admin check` doit répondre que la villa est prête.

| Plan | |
|---|---|
| Vue d'ensemble | ![Vue 3D](docs/villa/vue-3d.png) |
| Rez-de-chaussée en coupe | ![Coupe](docs/villa/vue-3d-coupe-rdc.png) |
| Plan du rez-de-chaussée | ![RDC](docs/villa/plan-rdc.png) |
| Plan de l'étage | ![Étage](docs/villa/plan-etage.png) |
| Plan du sous-sol | ![Sous-sol](docs/villa/plan-sous-sol.png) |

**Où est quoi**

- **Rez-de-chaussée, côté vignes** : salon (accueil, billard, cheminée, baie vitrée sur la terrasse),
  salle à manger (table de 18 couverts), cuisine, bar.
- **Rez-de-chaussée, côté cour** : fumoir (fermé à clé), salle de bain (son miroir sans tain donne sur le hall),
  hall d'honneur sur deux niveaux avec le grand escalier, escalier de la cave, garage (la Ferrari et une voiture de collection).
- **Étage** (par le grand escalier) : bibliothèque, bureau du Parrain (coffre-fort, téléphone), chambre du Parrain (décor),
  galerie au-dessus du hall.
- **Sous-sol** : la cave (fermée à clé) avec ses rangs de fûts et le tableau électrique.
- **Dehors** : la terrasse et le jardin forment une seule pièce (vignes, pergola, piscine, pavillon de dégustation, vieux puits).
  La cour d'honneur et les jardins latéraux ne sont pas des pièces : on ne peut y faire aucune action.

**Les passages secrets** (clic droit près de la porte cachée)

| Passage | Côté A | Côté B | Couloir |
|---|---|---|---|
| `bibliotheque-bureau` | meuble sculpté du mur de livres | panneau de bois du bureau | salle secrète des archives, où est caché le **registre** |
| `cave-garage` | gros fût dans le mur sud de la cave | trappe en fer au sol du garage | tunnel des contrebandiers |
| `fumoir-terrasse` | meuble à cigares du fumoir | le vieux puits au milieu des vignes | long tunnel sous la maison |

**Les cachettes du code** : le tableau de la bibliothèque, un fût marqué d'une bougie au fond de la cave,
la boîte à gants près de la Ferrari.

Le plan est décrit dans `src/main/java/fr/lorens/mafiamc/villa/VillaPlan.java` : on peut y changer une pièce,
puis relancer la commande.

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
   si on a le droit (Garde du corps, clé ancienne, ou passages ouverts à tous).
4. `/mafia admin check` liste ce qui manque. `/mafia admin reload` recharge `config.yml` et `arena.yml`.

## Jouer

- `/mafia join` / `/mafia leave` : s'asseoir à table ou partir.
- `/mafia start` (admin) : lance la soirée avec les inscrits. `/mafia start force` permet de tester à partir de 2 joueurs.
- `/mafia stop` (admin) : arrête tout, sans écran de fin.
- `/mafia role` : revoir son rôle et ce qu'on sait.
- `/mafia indic <joueur>` : l'Inspecteur envoie ses soupçons à l'Agent infiltré.

Les pouvoirs passent par un objet de rôle dans l'inventaire (clic droit). Les actions qui tuent,
sabotent ou volent se « canalisent » quelques secondes : il faut rester seul dans la pièce,
sinon l'action est annulée et pourra être retentée.

| Rôle | Objet | Pouvoir |
|---|---|---|
| Femme du Parrain | Fiole de poison | Au bar, entrée ou plat : empoisonne un verre, puis un toast à la famille a lieu 30 s plus tard |
| Cuisinier | Poison du chef | En cuisine, juste avant le plat (5:00 à 7:00) : la victime meurt au service du plat |
| Neveu | Pistolet | Dans la cave, après l'apéritif : coupure de courant de 20 s, puis clic droit sur un joueur de la même pièce |
| Chauffeur | Explosif | Au garage, entrée ou plat : piège la Ferrari, le Parrain reçoit la mission de la déplacer |
| Garde du corps | Corde, Passe-partout | Étrangle dans un passage secret ; ouvre les passages à tous pendant 1 min (une fois) |
| Soldat | Clé de la cave | Ouvre la cave à tous pendant 30 s (recharge 2 min) |
| Agent infiltré | Insigne | Au bureau, au dessert : descente de police, tout le monde au hall, il arrête un joueur |
| Inspecteur | Carnet | Au bureau : 1er appel = 3 noms dont l'Agent, 2e appel = le nom exact |
| Cambrioleur | (main) | Clic droit sur les 3 cachettes du code, puis sur le coffre |
| Police | (main) | Clic droit sur le registre : 2 noms dont celui du Parrain |
| Consigliere | — | Apprend un membre de la Mafia à chaque plat servi |
| Comptable | — | Connaît les autres Traîtres dès le début |

Composition : Police (Agent + Inspecteur) à partir de 7 joueurs, Cambrioleur à partir de 9,
Traîtres = 25 % des joueurs (au moins 2). Au-delà des rôles prévus, la Mafia reçoit des Soldats
et les Traîtres des Complices (sans pouvoir de mort). À 12 joueurs on retrouve exactement
le récap : 6 Mafia, 3 Traîtres, 2 Police, 1 Cambrioleur.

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

- La cave et le fumoir sont **fermés à clé** hors events (livraison du vin, partie de cartes, clé du Soldat).
  Les passages secrets permettent d'y entrer quand même.
- La partie de cartes donne la **clé ancienne** au premier joueur qui entre au fumoir. Une mission réussie
  a aussi 10 % de chance de la donner, tant que personne ne l'a trouvée.
- Une mission solo est donnée toutes les 90 s ; il faut rester 3 s dans la pièce. On a 60 s pour rejoindre un event obligatoire.
- Les morts sont annoncées à tous (nom et pièce, sans la cause), la cause est révélée à la fin.
- Le Cambrioleur doit être dans le hall à 15:00 pour repartir avec le butin.
- Un joueur qui se déconnecte compte comme parti ; si c'est le Parrain, les Traîtres gagnent.

Tous les horaires (déroulé du repas, fenêtres des pouvoirs, durées) sont dans `config.yml`.
