---
name: Serein
description: Wallet Solana natif pour le Seeker, habillé comme le tableau d'une salle de sport
colors:
  jaune-salle: "#FFD600"
  anthracite: "#16191C"
  anthracite-tuile: "#24292D"
  anthracite-relief: "#30363B"
  barre-nuit: "#101315"
  contour-nuit: "#4A535B"
  craie: "#FFFFFF"
  gris-vestiaire: "#A9B1B8"
  vert-hausse: "#3DDC84"
  rouge-danger: "#FF6B5E"
  orange-attention: "#FF9A3C"
  sol-clair: "#F3F4F5"
  gris-clair-relief: "#E7E9EB"
  filet-clair: "#DADDE0"
  contour-clair: "#8A9299"
  gris-texte-clair: "#4F575E"
  jaune-texte-clair: "#7A5C00"
  vert-hausse-clair: "#16803C"
  rouge-danger-clair: "#C62828"
  orange-attention-clair: "#B45309"
typography:
  display-large:
    fontFamily: "Barlow Condensed, sans-serif-condensed"
    fontSize: "80px"
    fontWeight: 900
    lineHeight: 1
  display:
    fontFamily: "Barlow Condensed, sans-serif-condensed"
    fontSize: "46px"
    fontWeight: 900
    lineHeight: 1.04
  headline:
    fontFamily: "Barlow Condensed, sans-serif-condensed"
    fontSize: "32px"
    fontWeight: 900
    lineHeight: 1.125
  title:
    fontFamily: "Barlow Condensed, sans-serif-condensed"
    fontSize: "24px"
    fontWeight: 800
    lineHeight: 1.17
  label:
    fontFamily: "Barlow Condensed, sans-serif-condensed"
    fontSize: "22px"
    fontWeight: 800
    lineHeight: 1.18
  body-title:
    fontFamily: "Montserrat, sans-serif"
    fontSize: "17px"
    fontWeight: 600
    lineHeight: 1.35
  body:
    fontFamily: "Montserrat, sans-serif"
    fontSize: "17px"
    fontWeight: 400
    lineHeight: 1.41
  body-small:
    fontFamily: "Montserrat, sans-serif"
    fontSize: "15px"
    fontWeight: 400
    lineHeight: 1.4
  caption:
    fontFamily: "Montserrat, sans-serif"
    fontSize: "12px"
    fontWeight: 600
    lineHeight: 1.33
    letterSpacing: "0.06em"
  data:
    fontFamily: "monospace"
    fontSize: "15px"
    fontWeight: 500
rounded:
  md: "8px"
spacing:
  xs: "4px"
  sm: "8px"
  tile: "14px"
  md: "16px"
  section: "24px"
components:
  button-primary:
    backgroundColor: "{colors.jaune-salle}"
    textColor: "{colors.anthracite}"
    typography: "{typography.label}"
    rounded: "{rounded.md}"
    height: "60px"
  button-primary-disabled:
    backgroundColor: "{colors.anthracite-relief}"
    textColor: "{colors.gris-vestiaire}"
  button-secondary:
    backgroundColor: "{colors.anthracite-tuile}"
    textColor: "{colors.craie}"
    typography: "{typography.label}"
    rounded: "{rounded.md}"
    height: "58px"
  big-action-primary:
    backgroundColor: "{colors.jaune-salle}"
    textColor: "{colors.anthracite}"
    typography: "{typography.label}"
    rounded: "{rounded.md}"
    height: "100px"
  big-action:
    backgroundColor: "{colors.anthracite-tuile}"
    textColor: "{colors.craie}"
    typography: "{typography.label}"
    rounded: "{rounded.md}"
    height: "100px"
  chip:
    backgroundColor: "{colors.anthracite-tuile}"
    textColor: "{colors.craie}"
    rounded: "{rounded.md}"
    height: "44px"
  chip-selected:
    backgroundColor: "{colors.jaune-salle}"
    textColor: "{colors.anthracite}"
  card:
    backgroundColor: "{colors.anthracite-tuile}"
    rounded: "{rounded.md}"
    padding: "16px"
  stat-tile:
    backgroundColor: "{colors.anthracite-tuile}"
    textColor: "{colors.craie}"
    rounded: "{rounded.md}"
    padding: "14px"
    height: "118px"
  stat-tile-todo:
    backgroundColor: "{colors.jaune-salle}"
    textColor: "{colors.anthracite}"
  tag:
    backgroundColor: "{colors.jaune-salle}"
    textColor: "{colors.anthracite}"
    padding: "3px 14px 3px 12px"
  nav-bar:
    backgroundColor: "{colors.barre-nuit}"
    textColor: "{colors.gris-vestiaire}"
  nav-indicator:
    backgroundColor: "{colors.jaune-salle}"
    textColor: "{colors.anthracite}"
  input:
    textColor: "{colors.craie}"
    rounded: "{rounded.md}"
---

# Design System: Serein

## Overview

**Creative North Star: "Le tableau de la salle"**

Serein se lit comme le tableau d'une salle de sport au petit matin : de gros chiffres penchés, un seul jaune pour ce qui compte, et la chose à faire mise en avant comme l'exercice du jour. Toute l'énergie est visuelle : les capitales condensées en italique, le jaune vif sur l'anthracite, l'étiquette penchée qui nomme une zone. Les textes, eux, restent calmes, au tutoiement, en phrases entières, sans aucune pression.

C'est une app d'usage (mode Operate) : on l'ouvre pour lire un solde, envoyer, recevoir ou échanger, souvent d'une main et souvent la nuit. La densité est faible, les zones tactiles sont grandes, et la hiérarchie tient en trois niveaux : le chiffre, l'action, la phrase. Le sombre est le mode de référence ; le clair en est une dérivation fidèle.

Le monde refuse le wallet crypto par défaut (bleu nuit, vert menthe, cartes molles identiques) et ne reprend jamais le logo, le nom ni les polices d'une vraie salle de sport : il n'en garde que l'esprit.

**Key Characteristics:**
- Anthracite profond, un seul jaune, aucune ombre, aucun dégradé.
- Deux voix typographiques : capitales condensées penchées pour ce qu'on regarde, sans géométrique droite pour ce qu'on lit.
- Le dollar d'abord, la quantité de jetons en second, les adresses en chasse fixe.
- Un seul rayon de coin (8 dp) et une seule autre géométrie : le penché.
- Des lignes entières cliquables d'au moins 48 dp.

## Colors

Une palette de salle de sport la nuit : trois marches d'anthracite, de la craie, et un jaune signal réservé à l'essentiel.

### Primary
- **Jaune salle** (jaune-salle) : l'action principale (Envoyer, le bouton qui conclut une étape), la pastille de l'onglet actif, la tuile « à faire », l'option choisie dans une rangée de choix, et l'étiquette penchée qui nomme une zone. En sombre il sert aussi de couleur de texte (actions de ligne « à faire », mot qui confirme un dialogue). En clair il reste sur des formes pleines et cède la place au jaune texte clair pour tout texte.

### Neutral
- **Anthracite** (anthracite) : le fond de chaque écran en sombre, et l'encre posée sur le jaune dans les deux modes.
- **Anthracite tuile** (anthracite-tuile) : tuiles, panneaux, cartes, fonds des boutons secondaires et des choix non sélectionnés.
- **Anthracite relief** (anthracite-relief) : filets entre lignes, bordures des boutons secondaires, fond des carrés d'icône et des boutons désactivés.
- **Barre nuit** (barre-nuit) : la barre d'onglets, un cran sous le fond pour l'ancrer.
- **Craie** (craie) : texte principal en sombre, fond des cartes en clair, et fond du QR code dans les deux modes.
- **Gris vestiaire** (gris-vestiaire) : texte secondaire, étiquettes de valeurs, onglets inactifs.
- **Sol clair, gris clair relief, filet clair, gris texte clair** : les équivalents du mode clair (fond, cartes en relief, filets, texte secondaire).

### Semantic
- **Vert hausse** (vert-hausse, vert-hausse-clair en clair) : variation positive, opération confirmée, point de sécurité réglé, puces de la vie privée.
- **Rouge danger** (rouge-danger, rouge-danger-clair) : baisse, erreur, avertissement bloquant.
- **Orange attention** (orange-attention, orange-attention-clair) : prix ancien, point de sécurité à régler, avertissement non bloquant.
- Les boîtes d'erreur et d'avertissement posent leur couleur sur un fond à 12–13 % de la même teinte, jamais sur du gris.

### Named Rules
**The Single Yellow Rule.** Le jaune ne sert qu'à l'action principale, à l'onglet actif, à ce qui reste à faire, au choix sélectionné et à l'étiquette penchée. Un écran qui montre plus de deux plages jaunes sans raison a perdu son signal.

**The Readable Yellow Rule.** Jamais de jaune en texte sur un fond clair : en mode clair, le texte « jaune » prend jaune-texte-clair, et les liens Material passent à l'anthracite.

**The Ink On Yellow Rule.** Sur le jaune, tout ce qui est écrit est en anthracite, étiquettes comprises. Jamais de gris sur le jaune.

## Typography

**Display Font:** Barlow Condensed, italique, graisses 700 / 800 / 900 (police condensée du système en secours)
**Body Font:** Montserrat, graisses 400 / 500 / 600 / 700
**Label/Mono Font:** la chasse fixe du système, droite, graisse 500, pour les adresses et identifiants

**Character:** une condensée très grasse et penchée qui crie les chiffres comme sur un tableau d'entraînement, posée à côté d'une géométrique large et posée qui parle doucement. Les deux polices sont libres (SIL Open Font License 1.1) et livrées dans l'app avec leur licence.

Les tailles du frontmatter sont en sp sur Android (le frontmatter les écrit en px pour rester lisible par les outils).

### Hierarchy
- **Display large** (900, 80 sp, interligne 1) : le solde de l'Accueil, seul.
- **Display** (900, 46 sp) : les grands chiffres secondaires (prix du SOL, compteurs de l'Accueil), le titre de fin d'un envoi.
- **Headline** (900, 30–34 sp) : titre d'écran (32 sp), question d'une étape (34 sp), titre de dialogue et statut de Sécurité (30 sp).
- **Title** (800, 24 sp) : titres de section (« MES ALERTES », « VIE PRIVÉE »).
- **Label** (800, 22 sp, capitales) : texte de tous les boutons et des actions de ligne ; 19 sp dans les choix et l'étiquette penchée.
- **Body title** (Montserrat 600, 17 sp) : titre d'une ligne de liste, nom d'un jeton.
- **Body** (Montserrat 400, 17 / 15 / 14 sp) : phrases, explications, avertissements.
- **Caption** (Montserrat 600, 12 sp, +0,06 em, capitales) : étiquette d'une valeur (« PRIX ACTUEL », « TON ADRESSE »).

### Named Rules
**The Two Voices Rule.** Barlow Condensed pour ce qu'on regarde (chiffres, titres, boutons), Montserrat pour ce qu'on lit. Jamais une phrase entière en condensée.

**The One Line Rule.** Un titre d'écran, un montant ou un libellé de bouton ne passe jamais à la ligne : il rétrécit (texte ajusté) jusqu'à un plancher, puis seulement s'il le faut, il se coupe proprement.

**The Upright Address Rule.** Les adresses et identifiants sont en chasse fixe droite, groupés par 4 caractères, jamais en italique : chaque caractère doit se distinguer.

## Layout

Une seule colonne, marges de 16 dp de chaque côté, écrans qui défilent verticalement. Les blocs d'un écran sont espacés de 14 dp ; un titre de section prend 10 dp de plus au-dessus de lui. L'intérieur d'une carte est à 16 dp, celui d'une tuile compteur à 14 dp.

L'Accueil tient en trois rangées sous le solde : trois gros boutons (Envoyer, Recevoir, Échanger), puis le tableau « AUJOURD'HUI » en grille 2 × 2 de compteurs de même hauteur. Les listes (actifs, activité, alertes, points de sécurité, carnet) sont des panneaux continus : pas d'espace entre les lignes, un filet décalé à hauteur du texte.

Les écrans doivent tenir avec le texte système agrandi à 130 % et avec des traductions plus longues : les lignes passent à 2 ou 3 lignes plutôt que de couper un mot, les icônes s'alignent sur la première ligne.

### Named Rules
**The Whole Row Rule.** Une ligne de liste, un interrupteur ou une case se touche sur toute sa largeur, avec au moins 48 dp de haut. Les boutons icône font 52 dp.

## Elevation & Depth

Aucune ombre. La profondeur vient de trois marches d'anthracite : le fond, la tuile un cran plus claire, le relief encore au-dessus (carrés d'icône, tuiles d'alerte dans une carte). La barre d'onglets descend d'un cran sous le fond et se sépare du contenu par un filet.

### Named Rules
**The Flat Floor Rule.** Rien ne flotte : pas d'ombre portée, pas de halo, pas de flou. Si deux surfaces doivent se distinguer, elles changent de marche d'anthracite.

## Shapes

Un seul rayon, des coins de 8 dp, pour les boutons, cartes, tuiles, champs, choix et dialogues. La seule autre géométrie est le penché, celui des lettres : l'étiquette jaune qui nomme une zone et la barre de progression sont des parallélogrammes inclinés comme l'italique. Les filets font 1 dp. Le widget suit le rayon imposé par le système.

### Named Rules
**The Lean Rule.** Seuls l'étiquette et la barre de progression penchent ; une carte ou un bouton ne penche jamais.

## Components

### Buttons
- **Shape:** coins de 8 dp, pleine largeur.
- **Primary:** fond jaune salle, encre anthracite, libellé en Label capitales, 60 dp de haut minimum ; icône de 24 dp à gauche si besoin ; un indicateur de chargement anthracite remplace l'icône pendant une attente.
- **Disabled:** fond anthracite relief, texte gris vestiaire.
- **Secondary:** fond anthracite tuile, bordure de 1 dp anthracite relief, texte craie, 58 dp ; son icône est jaune (grise quand il est désactivé).
- **Row action:** un mot en capitales au bout d'une ligne (« VÉRIFIER », « CHANGER », « ANNULER ») : jaune quand c'est à faire, craie sinon.

### Big actions
Les trois boutons de l'Accueil : 100 dp de haut, icône de 32 dp au-dessus du libellé. Envoyer est plein jaune ; Recevoir et Échanger sont en anthracite tuile avec une icône jaune.

### Chips
- **Style:** fond anthracite tuile, filet anthracite relief, libellé condensé 19 sp en capitales, 44 dp (cible tactile portée à 48 dp par Material).
- **State:** le choix sélectionné est plein jaune avec encre anthracite. Les rangées de choix défilent horizontalement quand elles débordent.

### Cards / Containers
- **Corner Style:** 8 dp.
- **Background:** anthracite tuile (blanc en clair).
- **Shadow Strategy:** aucune (voir Elevation & Depth).
- **Border:** aucune.
- **Internal Padding:** 16 dp.
- **Panneau:** variante sans marge intérieure pour les listes, lignes séparées par un filet décalé.

### Inputs / Fields
- **Style:** champ Material à contour, coins de 8 dp, pleine largeur, libellé en Montserrat.
- **Focus:** contour et libellé passent à la couleur primaire du thème (jaune en sombre, anthracite en clair).
- **Error / Disabled:** comportement Material par défaut, message d'aide en phrase complète.

### Navigation
Barre d'onglets Material à 5 entrées (Accueil, Actifs, Activité, Alertes, Sécurité), fond barre nuit, icônes de 26 dp. L'onglet actif porte une pastille jaune avec icône anthracite et libellé craie ; les autres sont gris vestiaire. Le retour système est toujours respecté, et chaque écran secondaire a une flèche retour de 52 dp à gauche de son titre.

### Dialogs
Fond anthracite tuile, coins de 8 dp, titre en capitales condensées, corps en phrases. Le mot qui confirme est jaune, celui qui annule est craie ; tous deux en capitales et à 48 dp de haut.

### Tag (signature)
L'étiquette jaune penchée qui nomme une zone (« SOLDE TOTAL », « SEED VAULT ») : parallélogramme jaune, texte condensé 19 sp anthracite. C'est la marque du thème ; elle reste rare.

### Stat tile (signature)
Un compteur du tableau « AUJOURD'HUI » : petite étiquette en Caption, grand chiffre en Display, une ligne dessous. La tuile de la chose à faire aujourd'hui est remplie de jaune, avec encre anthracite et une flèche ; les autres restent en anthracite tuile.

### Slant bar
La barre de progression penchée de 10 dp (objectif, étapes d'un envoi) : piste anthracite relief, remplissage jaune. Une petite progression s'affiche quand même comme un court bloc, jamais comme un trait.

### Status blocks
Fin d'opération : carré de 88 dp vert (confirmé) ou gris (en route) avec une icône, puis le titre en Display. Erreurs et avertissements : icône de 28 dp et texte sur un fond teinté de leur couleur ; une erreur dit ce qui s'est passé puis quoi faire.

## Do's and Don'ts

### Do:
- **Do** réserver le jaune salle à l'action principale, à l'onglet actif, à ce qui reste à faire et au choix sélectionné.
- **Do** écrire les boutons, titres et chiffres en capitales condensées penchées, et les phrases en Montserrat droite.
- **Do** montrer le dollar d'abord et la quantité de jetons en second, en gris vestiaire.
- **Do** grouper les adresses par 4 caractères en chasse fixe droite.
- **Do** rendre chaque ligne entièrement touchable (48 dp minimum) et donner un libellé TalkBack à chaque bouton icône.
- **Do** vérifier chaque écran sur le Seeker en sombre, en clair et avec le texte à 130 %.
- **Do** garder les textes calmes : tutoiement, phrases complètes, jamais d'urgence.

### Don't:
- **Don't** utiliser d'emoji ni de symbole texte (✓, →, ⚠) à la place d'une icône dessinée.
- **Don't** poser une petite étiquette au-dessus d'un titre : le titre parle seul.
- **Don't** ajouter d'ombre, de dégradé, de flou ou de deuxième couleur d'accent.
- **Don't** écrire du jaune sur fond clair, ni du gris sur du jaune.
- **Don't** reprendre le logo, le nom ou les polices d'une vraie salle de sport.
- **Don't** parler d'IA, d'algorithme ou d'assistant, dans aucun texte.
- **Don't** faire pencher une carte, un bouton ou un champ : seuls l'étiquette et la barre de progression penchent.
