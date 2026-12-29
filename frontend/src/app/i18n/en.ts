/**
 * English texts of the user interface. This file defines which keys exist; the other languages
 * have to provide the same ones. Values in {braces} are filled in by LanguageService.t().
 */
export const en = {
  'common.yourName': 'Your name',
  'common.enterName': 'Enter name',
  'common.joinGame': 'Join game',
  'common.leaveGame': 'Leave game',
  'common.copyLink': 'Copy link',
  'common.continue': 'Continue',
  'common.unknownError': 'Unknown error',
  'common.tooManyRequests': 'Too many attempts from your network. Please wait a moment and try again.',
  'common.serverFull': 'All game rooms are taken right now. Please try again in a few minutes.',
  'common.waitingForOthers': 'Waiting for the other players…',

  'language.label': 'Language',
  'language.gameLabel': 'Game language',

  'app.confirmLeave': 'Really leave the game? You will lose your points.',

  'welcome.titleLead': 'The real',
  'welcome.lede': 'One sentence, one missing word. Everyone bluffs — you guess which suggestion came from the Sphinx.',
  'welcome.currentGame': 'Your current game',
  'welcome.playingAs': 'as {name}',
  'welcome.resume': 'Back to the game',
  'welcome.resumeError': 'The game is no longer available.',
  'welcome.resumeRetry': 'Could not get back to the game. Please try again in a moment.',
  'welcome.createError': 'Could not create the game.',
  'welcome.dirtyDeck': 'Dirty deck',
  'welcome.dirtyDeckHint': 'Naughty sentences, for adults only',
  'welcome.newGame': 'New game',

  'join.heading': 'Enter the game code',
  'join.code': 'Game code',
  'join.submit': 'Join',
  'join.back': 'Back',
  'join.notFound': 'Game not found.',
  'join.nameTaken': 'This name is already taken in this game.',
  'join.full': 'The game is already full.',

  'lobby.kicker': 'Waiting room',
  'lobby.heading': 'Share the code or the link',
  'lobby.dirtyDeck': 'Dirty deck · adults only',
  'lobby.qrLabel': 'QR code with the link to this game',
  'lobby.qrHint': 'Scan to join this game',
  'lobby.copied': 'Copied!',
  'lobby.players': 'Players',
  'lobby.freeSeat': 'open',
  'lobby.start': 'Start game',
  'lobby.missingOne': '1 more player needed to start',
  'lobby.missingMany': '{count} more players needed to start',
  'lobby.waitingForHost': 'Waiting for the host to start the game…',

  'rules.label': 'Game rules',
  'rules.heading': 'How it works',
  'rules.sphinx': 'Each round, one player is chosen as the Sphinx.',
  'rules.sentence': 'A sentence appears in which at least one word has been replaced by <i>Walter</i>.',
  'rules.replace': 'Everyone secretly replaces the <i>Walter</i> placeholders with the suggestion they think suits the Sphinx best.',
  'rules.guess': 'Then you guess which suggestion really came from the Sphinx.',
  'rules.points': 'Points',
  'rules.pointsGuess': "Everyone who picked the Sphinx's answer gets a point.",
  'rules.pointsAuthor': 'Authors whose suggestion was picked get a point — and that includes the Sphinx.',
  'rules.pointsDuplicate': 'Suggestions submitted by more than one player score no points.',
  'rules.pointsTooEasy': 'If everyone correctly picks the Sphinx, everyone gets a point except the Sphinx — too easy.',
  'rules.close': 'Close',

  'countdown.label': 'Time left',

  'error.heading': 'Something went wrong',
  'error.retry': 'Try again',
  'error.backToStart': 'Back to the start page',
  'error.alreadyRunning': 'The game is already in progress. Please try again later.',
  'error.notFound': 'The game was not found.',
  'error.full': 'The game is already full. Please try again later.',
  'error.ended': 'The game has ended.',
  'error.notEnoughPlayers': 'Not enough players joined in time. Please try again.',

  'gameInfo.playingAs': 'Playing as',
  'gameInfo.game': 'Game {id}',

  'sphinx.you': 'You are the Sphinx',
  'sphinx.other': 'Sphinx: {name}',
  'sphinx.questionYou': 'What would you replace “Walter” with?',
  'sphinx.questionOther': 'What would {name} replace “Walter” with?',

  'proposition.label': 'Your suggestion — what goes in the gap?',
  'proposition.placeholder': 'Walter replacement {number} (max. {max} characters)',
  'proposition.submit': 'Submit',
  'proposition.sendError': 'Your suggestion could not be sent.',

  'selection.headingSphinx': 'What the others came up with',
  'selection.heading': 'Which suggestion is from the Sphinx?',
  'selection.authors': '{count} authors',
  'selection.own': 'Your suggestion',
  'selection.confirm': 'Confirm pick',
  'selection.sendError': 'Your pick could not be sent.',

  'results.sphinxAnswer': "The Sphinx's answer was",
  'results.noSphinxAnswer': 'The Sphinx gave no answer',
  'results.ranking': 'Ranking',
  'results.allSuggestions': 'All suggestions & who picked what',
  'results.by': 'By',
  'results.pickedBy': 'Picked by',
  'results.nobody': 'nobody',

  'game.missingOne': '1 more player needed for the next round. Game code: {code}',
  'game.missingMany': '{count} more players needed for the next round. Game code: {code}',

  'overlay.loading': 'One moment…',
  'overlay.joining': 'Joining game {id}',
  'overlay.waiting': 'Waiting for other players',
  'overlay.waitingFor': 'Waiting for {names}',
  'overlay.waitingForAnswerOne': 'Waiting for an answer from {names}',
  'overlay.waitingForAnswerMany': 'Waiting for answers from {names}',
  'overlay.waitingForPickOne': 'Waiting for a pick from {names}',
  'overlay.waitingForPickMany': 'Waiting for picks from {names}',
  'overlay.namesAnd': '{names} and {last}',
  'overlay.namesMore': '{names} and {count} more',
  'overlay.progress': '{completed} of {expected}',
};

export type TranslationKey = keyof typeof en;
export type Translations = Record<TranslationKey, string>;
