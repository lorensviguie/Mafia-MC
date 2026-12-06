package fr.lorens.mafiamc.model;

public enum Role {
    PARRAIN(Camp.MAFIA, "le Parrain",
            "Reste en vie et libre jusqu'au départ de la soirée. Tu connais ta Femme."),
    FEMME(Camp.MAFIA, "la Femme du Parrain",
            "Tu connais le Parrain. Au bar, pendant l'entrée ou le plat, empoisonne le verre d'un invité (Toast à la famille)."),
    CONSIGLIERE(Camp.MAFIA, "le Consigliere",
            "À chaque plat servi, tu découvres l'identité d'un membre de la Mafia."),
    GARDE(Camp.MAFIA, "le Garde du corps",
            "Tu ouvres les passages secrets. Tu peux étrangler un invité, seulement dans un passage secret."),
    CUISINIER(Camp.MAFIA, "le Cuisinier",
            "En cuisine, avant le plat principal, empoisonne l'assiette d'un invité (Plat du chef)."),
    SOLDAT(Camp.MAFIA, "le Soldat",
            "Tu gardes la clé de la cave et peux l'ouvrir quelques instants."),
    COMPTABLE(Camp.TRAITRES, "le Comptable",
            "Tu connais les autres Traîtres. Aide-les à tuer le Parrain."),
    NEVEU(Camp.TRAITRES, "le Neveu",
            "Dans la cave, après l'apéritif, coupe le courant puis abats un invité dans la même pièce que toi."),
    CHAUFFEUR(Camp.TRAITRES, "le Chauffeur",
            "Au garage, pendant l'entrée ou le plat, piège la Ferrari. Le premier qui monte dedans explose."),
    COMPLICE(Camp.TRAITRES, "un Complice",
            "Tu n'as pas de pouvoir de mort. Trouve le Parrain et guide les autres Traîtres."),
    AGENT(Camp.POLICE, "l'Agent infiltré",
            "Au dessert, depuis le téléphone du bureau, lance une descente de police et arrête un invité. Une seule fois."),
    INSPECTEUR(Camp.POLICE, "l'Inspecteur",
            "Téléphone au commissariat (bureau, seul) pour découvrir qui est l'Agent infiltré, puis envoie-lui tes soupçons avec /mafia indic."),
    CAMBRIOLEUR(Camp.NEUTRE, "le Cambrioleur",
            "Trouve les 3 parties du code, ouvre le coffre du bureau et sois encore là au départ de la soirée.");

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
