# Product

<!-- impeccable:product-schema 1 -->

## Platform

android

## Users

Habitués de Solana qui possèdent un Solana Seeker. Ils utilisent déjà Phantom, Solflare ou Seed Vault Wallet et savent ce qu'est un jeton ou une adresse, mais veulent un wallet plus clair et mieux protégé. Ils ouvrent l'app sur leur Seeker pour voir leur solde, envoyer, recevoir et échanger, souvent vite et une main sur le téléphone.

## Product Purpose

Serein est un wallet Solana natif pour le Seeker : solde en dollars, envoyer, recevoir, échanger, historique, alertes de prix et bilan de sécurité. Il réussit quand aucun envoi ne part par erreur : avant chaque signature, l'utilisateur sait exactement ce qui va quitter son wallet, vers qui, et ce que ça coûte.

## Positioning

La protection avant chaque envoi. Avant de signer, Serein simule l'opération sur le réseau sans rien envoyer et l'écrit en une phrase (« Tu envoies 20 $ (0,13 SOL) à 7xK…9fQ. Frais : 0,01 $. »). Il fait confirmer l'adresse par ses 4 premiers et 4 derniers caractères, et prévient en cas de nouvelle adresse, de plus de 50 % du solde, de jeton suspect ou d'adresse remplacée dans le presse-papiers. Un plafond d'envoi par jour s'ajoute à tout ça. Les clés restent dans le Seed Vault : Serein ne les touche jamais.

## Operating Context

- Téléphone Solana Seeker (Android, écran 1200 × 2670, lecteur d'empreinte sur le bouton marche).
- Signatures et connexion par Mobile Wallet Adapter vers Seed Vault Wallet.
- Données via le relais dédié de Serein (dossier `relay/`) : RPC Solana, échanges Jupiter et données CoinGecko (dont CoinGecko Onchain), avec un cache de 60 s.
- Widget d'écran d'accueil (solde et variation sur 24 h).
- Notification quotidienne facultative, à l'heure choisie, une par jour au maximum.

## Capabilities and Constraints

- 5 onglets en bas : Accueil, Actifs, Activité, Alertes, Sécurité. Accueil en 3 écrans au maximum.
- Envoyer en 3 étapes (à qui, combien, vérifier). Échanger avec deux champs. Recevoir avec QR et adresse.
- Verrou par empreinte ou code, qui se referme après 1 minute en arrière-plan. Captures d'écran bloquées sur les écrans sensibles.
- Montants en dollars, avec la quantité de jetons en second. « Propulsé par l'API CoinGecko » (« Powered by CoinGecko API ») affiché en lien près des données, comme le propose le guide d'attribution de CoinGecko. Les prix anciens sont signalés par « Mis à jour il y a X min ».
- Kotlin + Jetpack Compose, minSdk 31.
- Publication sur le Solana dApp Store, en français d'abord, puis en anglais : les textes doivent supporter des traductions plus longues.

## Brand Commitments

- Nom : Serein.
- Voix calme et rassurante, au tutoiement, phrases simples et complètes, sans jargon, même pour des habitués.
- Ne jamais parler d'IA, d'algorithmes ou d'assistants.
- Mode sombre et boutons larges, demandés dans le cahier des charges.
- Les erreurs disent ce qui s'est passé et quoi faire.
- Série de jours sans pression ; aucune urgence artificielle.
- Thème visuel choisi le 2026-12-09 : « thème salle de sport » (anthracite, jaune vif, grandes capitales penchées). Un esprit, pas une marque : aucun logo, nom ni police d'une vraie salle de sport.
- La voix reste calme même dans ce thème énergique : l'énergie est visuelle, jamais une pression dans les textes.
- L'ancienne identité (bouclier avec coche, vert menthe, Material par défaut) est abandonnée.

## Evidence on Hand

Aucun témoignage, aucun chiffre d'utilisateurs, aucun avis : ne pas en inventer. Les données réelles affichées pendant les tests sont celles du wallet de l'utilisateur et ne doivent pas apparaître dans des visuels publiés.

## Product Principles

1. Rien ne part sans être compris : ce qui quitte le wallet est montré en clair avant la signature.
2. Le calme plutôt que la pression : pas d'urgence, pas de jeu, une notification par jour au maximum.
3. Clair même pour un habitué : le dollar d'abord, des phrases entières, chaque avertissement explique quoi faire.
4. Les clés ne quittent jamais le Seed Vault.
5. Rien ne sort de l'app à part ce que les écrans demandent : ni pistage, ni email, ni téléphone.

## Accessibility & Inclusion

Grandes zones tactiles, contrastes lisibles de nuit, textes qui supportent l'agrandissement du système et les libellés TalkBack. Les textes doivent rester lisibles après traduction en anglais.
