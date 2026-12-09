package fr.lorens.mafiamc.model;

public enum Role {
    PARRAIN(Camp.MAFIA, "le Parrain",
            "Reste en vie et libre jusqu'au départ de la soirée. Tu connais ta Femme. En venant aux events obligatoires, tu gagnes des exposés : 3 rôles possibles pour un invité."),
    FEMME(Camp.MAFIA, "la Femme du Parrain",
            "Tu connais le Parrain. Au bar, pendant l'entrée ou le plat, empoisonne le verre d'un invité (Toast à la famille)."),
    CONSIGLIERE(Camp.MAFIA, "le Consigliere",
            "À chaque event obligatoire où tu es présent, tu découvres l'identité d'un membre de la Mafia (nombre limité selon la table)."),
    GARDE(Camp.MAFIA, "le Garde du corps",
            "Tu ouvres les passages secrets. Tu peux étrangler un invité, seulement dans un passage secret."),
    CUISINIER(Camp.MAFIA, "le Cuisinier",
            "En cuisine, avant le plat principal, empoisonne l'assiette d'un invité (Plat du chef)."),
    SOLDAT(Camp.MAFIA, "le Soldat",
            "Tu gardes la clé de la cave : tu peux l'ouvrir à tous, pour le reste de la soirée. Par la grille de la cave, tu entres dans la prison et tu libères un détenu toutes les 2 min."),
    MEDECIN(Camp.MAFIA, "le Médecin",
            "Au bar ou en cuisine, là où l'on empoisonne, choisis un invité : il est immunisé contre le poison. Tu peux changer d'avis tant que tu n'as sauvé personne ; dès que tu sauves quelqu'un, ton pouvoir est perdu."),
    FAUSSAIRE(Camp.MAFIA, "le Faussaire",
            "Tu connais la salle secrète du registre (bibliothèque). Fais un clic droit sur les pages du registre cachées dans le domaine pour les corrompre : un camp qui lit le registre avec 3 pages corrompues obtient 4 noms au lieu de 2, sans aucun Traître."),
    PORTIER(Camp.MAFIA, "le Portier",
            "Tu as un modèle dans la famille. Premier présent à un event obligatoire (ou dans les 5 s), tu apprends combien de meurtres un invité a commis. Si ton modèle meurt, tu deviens neutre : tue son assassin pour gagner."),
    VEILLEUR(Camp.MAFIA, "le Veilleur de nuit",
            "Tu as une lampe torche. Au poste de sécurité, les caméras te montrent où se trouve le Parrain."),
    MEMBRE(Camp.MAFIA, "un Membre de la famille",
            "Tu n'as pas de pouvoir. Ouvre l'œil, protège le Parrain et démasque les Traîtres."),
    USURPATEUR(Camp.MAFIA, "l'Usurpateur",
            "Une fois, fais un clic droit sur un cadavre avec ton masque : tu apprends le rôle du mort. Le Marchand peut recharger ton masque."),
    TAUPE(Camp.MAFIA, "la Taupe",
            "Tu lis le chat secret des Traîtres et tu peux y écrire : les messages sont sans pseudo, ils te prendront pour l'un des leurs."),
    COMPTABLE(Camp.TRAITRES, "le Comptable",
            "Tu connais les autres Traîtres et les passages secrets. Aide-les à tuer le Parrain."),
    NEVEU(Camp.TRAITRES, "le Neveu",
            "Seul dans la cave, fais un clic droit avec ton pistolet pour couper le courant, puis profite du noir pour abattre un invité (une balle)."),
    CHAUFFEUR(Camp.TRAITRES, "le Garagiste",
            "Au garage, pendant l'entrée ou le plat, piège la Ferrari, puis donne les clés à un invité (clic droit) : il est obligé d'aller la déplacer, et elle explose."),
    JARDINIER(Camp.TRAITRES, "le Jardinier",
            "Dans les vignes, sans témoin autour, tue au sécateur un invité qui n'a pas de lampe."),
    PICKPOCKET(Camp.TRAITRES, "le Pickpocket",
            "Avec tes gants, fais un clic droit sur un invité qui te tourne le dos : tu lui voles de l'or sans qu'il le sente, toutes les 90 s."),
    COMPLICE(Camp.TRAITRES, "un Complice",
            "Tu n'as pas de pouvoir de mort. Trouve le Parrain et guide les autres Traîtres."),
    AGENT(Camp.POLICE, "l'Agent infiltré",
            "Tu connais les passages secrets et tu lis le chat secret des Traîtres. Au dessert, depuis le téléphone du bureau, lance une descente de police et arrête un invité. Une seule fois."),
    INSPECTEUR(Camp.POLICE, "l'Inspecteur",
            "Téléphone au commissariat (bureau, seul) pour découvrir qui est l'Agent infiltré, puis envoie-lui tes soupçons avec /mafia indic."),
    LEGISTE(Camp.POLICE, "le Légiste",
            "Avec ta trousse, fais un clic droit sur un cadavre : tu apprends de quel camp est le tueur."),
    BRIGADIER(Camp.POLICE, "le Brigadier",
            "Une fois, passe les menottes à un invité (clic droit sur lui) : il part en prison. Le Marchand peut te redonner des menottes."),
    CAMBRIOLEUR(Camp.NEUTRE, "le Cambrioleur",
            "Trouve les 3 parties du code, ouvre le coffre du bureau et sois encore là au départ de la soirée."),
    PAPARAZZI(Camp.NEUTRE, "le Paparazzi",
            "Photographie la scène d'un meurtre juste après qu'il a eu lieu, et sois encore en vie à la fin."),
    AMANT(Camp.NEUTRE, "l'Amant",
            "Ton âme sœur est tirée au hasard parmi les invités : tu gagnes si elle survit à la soirée. Une fois, offre-lui ta rose (clic droit sur elle) : elle échappera à la prochaine mort.");

    private final Camp camp;
    private final String displayName;
    private final String description;

    Role(Camp camp, String displayName, String description) {
        this.camp = camp;
        this.displayName = displayName;
        this.description = description;
    }

    public Camp camp() {
        return camp;
    }

    public String displayName() {
        return displayName;
    }

    public String description() {
        return description;
    }
}
